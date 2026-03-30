package com.boot41.cardplatform.service.ledger;

import com.boot41.cardplatform.dto.ledger.CreateStatementExportRequest;
import com.boot41.cardplatform.dto.ledger.CreateStatementExportResponse;
import com.boot41.cardplatform.dto.ledger.StatementExportStatusResponse;
import com.boot41.cardplatform.entity.ledger.StatementExportEntity;
import com.boot41.cardplatform.entity.ledger.StatementExportFormat;
import com.boot41.cardplatform.entity.ledger.StatementExportStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.event.ledger.StatementExportCompletedEvent;
import com.boot41.cardplatform.event.ledger.StatementExportFailedEvent;
import com.boot41.cardplatform.event.ledger.StatementExportRequestedEvent;
import com.boot41.cardplatform.exception.ForbiddenOperationException;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.idempotency.IdempotencyReplay;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.stripe.ledger.StripeLedgerEnrichmentPort;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.ledger.StatementExportRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class StatementExportService {

    private static final String IDEMPOTENCY_SCOPE_PREFIX = "STATEMENT_EXPORT_CREATE";

    private final StatementExportRepository statementExportRepository;
    private final UserRepository userRepository;
    private final CardRepository cardRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionSpecificationFactory transactionSpecificationFactory;
    private final LedgerQueryValidator ledgerQueryValidator;
    private final IdempotencyService idempotencyService;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final StripeLedgerEnrichmentPort stripeLedgerEnrichmentPort;

    @Value("${app.ledger.export.dir:/tmp/cardplatform-exports}")
    private String exportDir;

    @Value("${app.ledger.export.download-token-ttl-seconds:900}")
    private long downloadTokenTtlSeconds;

    @Value("${app.ledger.export.file-expiry-hours:24}")
    private long fileExpiryHours;

    @Value("${app.ledger.export.page-size:500}")
    private int exportPageSize;

    @Transactional
    public CreateStatementExportResponse createExport(UUID userId, CreateStatementExportRequest request, String idempotencyKey) {
        if (request.format() != StatementExportFormat.CSV) {
            throw new IllegalArgumentException("Only CSV export format is supported");
        }

        LedgerQueryValidator.ValidatedExportFilters validatedFilters = ledgerQueryValidator.validateExportFilters(request.filters());

        if (validatedFilters.cardId() != null) {
            cardRepository.findByIdAndUser_Id(validatedFilters.cardId(), userId)
                    .orElseThrow(() -> new ForbiddenOperationException("cardId does not belong to authenticated user"));
        }

        String scope = IDEMPOTENCY_SCOPE_PREFIX + ":" + userId;
        String payload = toJson(request);

        Optional<IdempotencyReplay> replay = idempotencyService.begin(scope, idempotencyKey, payload);
        if (replay.isPresent()) {
            return fromJson(replay.get().responseBody(), CreateStatementExportResponse.class);
        }

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        StatementExportEntity export = new StatementExportEntity();
        export.setUser(user);
        export.setFormat(request.format());
        export.setFiltersJson(objectMapper.valueToTree(validatedFilters));
        export.setIncludeStripeMetadata(Boolean.TRUE.equals(request.includeStripeMetadata()));
        export.setStatus(StatementExportStatus.QUEUED);
        export.setRequestedAt(now);

        export = statementExportRepository.save(export);

        outboxService.publish(
                "ledger.statement.export.requested.v1",
                export.getId().toString(),
                new StatementExportRequestedEvent(export.getId(), userId, export.getFormat().name(), now));

        CreateStatementExportResponse response = new CreateStatementExportResponse(
                export.getId(),
                export.getStatus().name(),
                export.getRequestedAt());

        idempotencyService.complete(scope, idempotencyKey, HttpStatus.ACCEPTED.value(), toJson(response));
        return response;
    }

    @Transactional
    public StatementExportStatusResponse getExportStatus(UUID userId, UUID exportId) {
        StatementExportEntity export = statementExportRepository.findByIdAndUser_Id(exportId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Statement export not found"));

        String downloadPath = null;
        String downloadToken = null;

        if (export.getStatus() == StatementExportStatus.COMPLETED && export.getFileUri() != null) {
            DownloadToken issued = issueDownloadToken(export);
            downloadPath = "/v1/user/transactions/statements/exports/" + export.getId() + "/download";
            downloadToken = issued.rawToken();
        }

        return new StatementExportStatusResponse(
                export.getId(),
                export.getStatus().name(),
                export.getFormat().name(),
                export.getFileName(),
                downloadPath,
                downloadToken,
                export.getExpiresAt(),
                export.getFailureReason());
    }

    @Transactional(readOnly = true)
    public DownloadedStatement downloadStatement(UUID userId, UUID exportId, String token) {
        if (token == null || token.isBlank()) {
            throw new ForbiddenOperationException("download token is required");
        }

        StatementExportEntity export = statementExportRepository.findByIdAndUser_Id(exportId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Statement export not found"));

        if (export.getStatus() != StatementExportStatus.COMPLETED) {
            throw new ForbiddenOperationException("Statement export is not completed");
        }
        if (export.getDownloadTokenHash() == null || export.getDownloadTokenExpiresAt() == null) {
            throw new ForbiddenOperationException("Download token is not active");
        }
        if (OffsetDateTime.now(ZoneOffset.UTC).isAfter(export.getDownloadTokenExpiresAt())) {
            throw new ForbiddenOperationException("Download token has expired");
        }

        String providedHash = idempotencyService.hash(token);
        if (!providedHash.equals(export.getDownloadTokenHash())) {
            throw new ForbiddenOperationException("Invalid download token");
        }

        Path base = Paths.get(exportDir).toAbsolutePath().normalize();
        Path filePath = Paths.get(export.getFileUri()).toAbsolutePath().normalize();

        if (!filePath.startsWith(base)) {
            throw new ForbiddenOperationException("Invalid export file path");
        }
        if (!Files.exists(filePath)) {
            throw new ResourceNotFoundException("Statement file not found");
        }

        try {
            byte[] bytes = Files.readAllBytes(filePath);
            return new DownloadedStatement(export.getFileName(), bytes);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read statement file", ex);
        }
    }

    @Transactional
    public void processQueuedExports() {
        List<StatementExportEntity> queued = statementExportRepository
                .findTop10ByStatusOrderByRequestedAtAsc(StatementExportStatus.QUEUED);

        for (StatementExportEntity export : queued) {
            int claimed = statementExportRepository.transitionToProcessing(
                    export.getId(),
                    StatementExportStatus.QUEUED,
                    StatementExportStatus.PROCESSING,
                    OffsetDateTime.now(ZoneOffset.UTC));
            if (claimed != 1) {
                continue;
            }
            processOneExport(export.getId());
        }
    }

    @Transactional
    public void processOneExport(UUID exportId) {
        StatementExportEntity export = statementExportRepository.findById(exportId)
                .orElseThrow(() -> new ResourceNotFoundException("Statement export not found"));

        try {
            LedgerQueryValidator.ValidatedExportFilters filters = fromJson(
                    export.getFiltersJson(),
                    LedgerQueryValidator.ValidatedExportFilters.class);

            Path outputDir = Paths.get(exportDir);
            Files.createDirectories(outputDir);

            String fileName = "statement_" + export.getId() + ".csv";
            Path outputPath = outputDir.resolve(fileName).normalize();
            writeCsv(outputPath, export.getUser().getId(), filters, export.isIncludeStripeMetadata());

            export.setStatus(StatementExportStatus.COMPLETED);
            export.setFileUri(outputPath.toString());
            export.setFileName(fileName);
            export.setFileChecksum(sha256Hex(outputPath));
            export.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
            export.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusHours(fileExpiryHours));
            export.setFailureReason(null);
            statementExportRepository.save(export);

            outboxService.publish(
                    "ledger.statement.export.completed.v1",
                    export.getId().toString(),
                    new StatementExportCompletedEvent(
                            export.getId(),
                            export.getUser().getId(),
                            export.getFileName(),
                            export.getExpiresAt(),
                            OffsetDateTime.now(ZoneOffset.UTC)));
        } catch (Exception ex) {
            log.error("Failed processing statement export {}", exportId, ex);
            export.setStatus(StatementExportStatus.FAILED);
            export.setFailureReason(ex.getMessage());
            export.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
            statementExportRepository.save(export);

            outboxService.publish(
                    "ledger.statement.export.failed.v1",
                    export.getId().toString(),
                    new StatementExportFailedEvent(
                            export.getId(),
                            export.getUser().getId(),
                            ex.getMessage(),
                            OffsetDateTime.now(ZoneOffset.UTC)));
        }
    }

    private void writeCsv(
            Path outputPath,
            UUID userId,
            LedgerQueryValidator.ValidatedExportFilters filters,
            boolean includeStripeMetadata) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            writer.write("transaction_id,created_at,amount,currency,status,merchant_name,merchant_mcc,merchant_country,card_last4,payment_intent_id,charge_id,fraud_decision,routing_reason,failure_reason,metadata");
            writer.newLine();

            int page = 0;
            while (true) {
                Specification<TransactionEntity> spec = transactionSpecificationFactory.forLedger(
                        userId,
                        filters.fromDate(),
                        filters.toDate(),
                        null,
                        filters.statuses(),
                        filters.minAmount(),
                        filters.maxAmount(),
                        filters.currency(),
                        filters.cardId(),
                        filters.q());

                Page<TransactionEntity> batch = transactionRepository.findAll(
                        spec,
                        PageRequest.of(page, exportPageSize, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));

                Map<String, StripeLedgerEnrichmentPort.StripeChargeMetadata> enrichment = Map.of();
                if (includeStripeMetadata) {
                    List<String> paymentIntentIds = batch.getContent().stream()
                            .map(TransactionEntity::getStripePaymentIntentId)
                            .filter(value -> value != null && !value.isBlank())
                            .distinct()
                            .toList();
                    if (!paymentIntentIds.isEmpty()) {
                        enrichment = stripeLedgerEnrichmentPort.enrichByPaymentIntentIds(paymentIntentIds)
                                .metadataByPaymentIntentId();
                    }
                }

                for (TransactionEntity tx : batch.getContent()) {
                    assertOwnership(tx, userId);
                    String paymentIntentId = tx.getStripePaymentIntentId();
                    StripeLedgerEnrichmentPort.StripeChargeMetadata stripe = paymentIntentId == null
                            ? null
                            : enrichment.get(paymentIntentId);

                    StripeEnrichmentSafetyResult safetyResult = stripe == null
                            ? StripeEnrichmentSafetyResult.valid(Map.of())
                            : sanitizeAndValidateMetadata(tx, stripe);
                    String chargeId = (stripe == null || !safetyResult.valid()) ? "" : nvl(stripe.chargeId());
                    Map<String, String> safeMetadata = safetyResult.safeMetadata();
                    String metadata = safeMetadata.isEmpty()
                            ? ""
                            : toJson(safeMetadata);

                    writer.write(String.join(",",
                            csv(tx.getId().toString()),
                            csv(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(tx.getCreatedAt())),
                            csv(tx.getAmount().toPlainString()),
                            csv(tx.getCurrency()),
                            csv(tx.getStatus().name()),
                            csv(tx.getMerchantName()),
                            csv(tx.getMerchantMcc()),
                            csv(tx.getMerchantCountry()),
                            csv(tx.getCard() == null ? "" : nvl(tx.getCard().getLast4())),
                            csv(nvl(paymentIntentId)),
                            csv(chargeId),
                            csv(tx.getFraudDecision() == null ? "" : tx.getFraudDecision().name()),
                            csv(nvl(tx.getRoutingReason())),
                            csv(nvl(tx.getFailureReason())),
                            csv(metadata)));
                    writer.newLine();
                }

                if (!batch.hasNext()) {
                    break;
                }
                page++;
            }
        }
    }

    private DownloadToken issueDownloadToken(StatementExportEntity export) {
        String rawToken = UUID.randomUUID() + "." + UUID.randomUUID();
        export.setDownloadTokenHash(idempotencyService.hash(rawToken));
        export.setDownloadTokenExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(downloadTokenTtlSeconds));
        statementExportRepository.save(export);
        return new DownloadToken(rawToken);
    }

    private String sha256Hex(Path file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = Files.readAllBytes(file);
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute file checksum", ex);
        }
    }

    private String nvl(String value) {
        return value == null ? "" : value;
    }

    private void assertOwnership(TransactionEntity tx, UUID userId) {
        if (tx.getUser() == null || tx.getUser().getId() == null || !userId.equals(tx.getUser().getId())) {
            throw new ForbiddenOperationException("Transaction visibility scope violation during export");
        }
    }

    private StripeEnrichmentSafetyResult sanitizeAndValidateMetadata(
            TransactionEntity tx,
            StripeLedgerEnrichmentPort.StripeChargeMetadata metadata) {
        if (metadata.metadata() == null || metadata.metadata().isEmpty()) {
            return StripeEnrichmentSafetyResult.valid(Map.of());
        }

        Map<String, String> safe = new java.util.LinkedHashMap<>();
        String expectedTransactionId = tx.getId() == null ? null : tx.getId().toString();

        for (Map.Entry<String, String> entry : metadata.metadata().entrySet()) {
            String key = entry.getKey();
            if (key == null) {
                continue;
            }
            if ("user_id".equalsIgnoreCase(key) || "customer_id".equalsIgnoreCase(key)) {
                continue;
            }
            if ("transaction_id".equalsIgnoreCase(key)) {
                String value = entry.getValue();
                if (expectedTransactionId != null && value != null && !expectedTransactionId.equals(value)) {
                    log.warn("Stripe metadata transaction_id mismatch in export. transactionId={}, stripeMetadataTransactionId={}",
                            expectedTransactionId,
                            value);
                    return StripeEnrichmentSafetyResult.invalid();
                }
            }
            safe.put(key, entry.getValue());
        }
        return StripeEnrichmentSafetyResult.valid(safe);
    }

    private record StripeEnrichmentSafetyResult(
            boolean valid,
            Map<String, String> safeMetadata) {

        private static StripeEnrichmentSafetyResult valid(Map<String, String> safeMetadata) {
            return new StripeEnrichmentSafetyResult(true, safeMetadata);
        }

        private static StripeEnrichmentSafetyResult invalid() {
            return new StripeEnrichmentSafetyResult(false, Map.of());
        }
    }

    private String csv(String value) {
        if (value == null) {
            return "";
        }
        String escaped = value.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize JSON", ex);
        }
    }

    private <T> T fromJson(JsonNode value, Class<T> type) {
        try {
            return objectMapper.treeToValue(value, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize JSON", ex);
        }
    }

    private <T> T fromJson(String value, Class<T> type) {
        try {
            return objectMapper.readValue(value, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize JSON", ex);
        }
    }

    public record DownloadedStatement(
            String fileName,
            byte[] bytes) {
    }

    private record DownloadToken(String rawToken) {
    }
}
