package com.boot41.cardplatform.service.ledger;

import com.boot41.cardplatform.dto.ledger.TransactionHistoryItemResponse;
import com.boot41.cardplatform.dto.ledger.TransactionHistoryRequest;
import com.boot41.cardplatform.dto.ledger.TransactionHistoryResponse;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.exception.ForbiddenOperationException;
import com.boot41.cardplatform.integration.stripe.ledger.StripeLedgerEnrichmentPort;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class LedgerQueryService {

    private final TransactionRepository transactionRepository;
    private final CardRepository cardRepository;
    private final TransactionSpecificationFactory transactionSpecificationFactory;
    private final LedgerQueryValidator ledgerQueryValidator;
    private final StripeLedgerEnrichmentPort stripeLedgerEnrichmentPort;

    public TransactionHistoryResponse getHistory(UUID userId, TransactionHistoryRequest request) {
        LedgerQueryValidator.ValidatedHistoryQuery validated = ledgerQueryValidator.validateHistory(request);

        if (validated.cardId() != null) {
            cardRepository.findByIdAndUser_Id(validated.cardId(), userId)
                    .orElseThrow(() -> new ForbiddenOperationException("cardId does not belong to authenticated user"));
        }

        Specification<TransactionEntity> spec = transactionSpecificationFactory.forLedger(
                userId,
                validated.fromDate(),
                validated.toDate(),
                validated.status(),
                null,
                validated.minAmount(),
                validated.maxAmount(),
                validated.currency(),
                validated.cardId(),
                validated.q());

        Page<TransactionEntity> page = transactionRepository.findAll(
                spec,
                PageRequest.of(
                        validated.page(),
                        validated.size(),
                        Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));

        Map<String, StripeLedgerEnrichmentPort.StripeChargeMetadata> enrichmentData = Map.of();
        boolean partialFailure = false;

        if (validated.includeStripeMetadata() && !page.getContent().isEmpty()) {
            List<String> paymentIntentIds = page.getContent().stream()
                    .map(TransactionEntity::getStripePaymentIntentId)
                    .filter(Objects::nonNull)
                    .filter(value -> !value.isBlank())
                    .distinct()
                    .collect(Collectors.toList());

            if (!paymentIntentIds.isEmpty()) {
                StripeLedgerEnrichmentPort.EnrichmentResult enrichmentResult = stripeLedgerEnrichmentPort
                        .enrichByPaymentIntentIds(paymentIntentIds);
                enrichmentData = enrichmentResult.metadataByPaymentIntentId();
                partialFailure = enrichmentResult.partialFailure();
            }
        }

        List<TransactionHistoryItemResponse> items = new ArrayList<>();
        for (TransactionEntity tx : page.getContent()) {
            assertOwnership(tx, userId);
            String paymentIntentId = tx.getStripePaymentIntentId();
            StripeLedgerEnrichmentPort.StripeChargeMetadata metadata = paymentIntentId == null
                    ? null
                    : enrichmentData.get(paymentIntentId);

            StripeEnrichmentSafetyResult safetyResult = StripeEnrichmentSafetyResult.empty();
            if (metadata != null) {
                safetyResult = sanitizeAndValidateMetadata(tx, metadata);
                if (!safetyResult.valid()) {
                    partialFailure = true;
                } else if (metadata.metadata() != null && !safetyResult.safeMetadata().equals(metadata.metadata())) {
                    partialFailure = true;
                }
            }

            items.add(new TransactionHistoryItemResponse(
                    tx.getId(),
                    tx.getCreatedAt(),
                    tx.getAmount(),
                    tx.getCurrency(),
                    tx.getStatus().name(),
                    tx.getMerchantName(),
                    tx.getMerchantMcc(),
                    tx.getMerchantCountry(),
                    toMaskedCard(tx.getCard()),
                    (validated.includeStripeMetadata() && paymentIntentId != null && safetyResult.valid())
                            ? new TransactionHistoryItemResponse.StripeMetadata(
                                    paymentIntentId,
                                    metadata == null ? null : metadata.chargeId(),
                                    new LinkedHashMap<>(safetyResult.safeMetadata()))
                            : null,
                    tx.getFailureReason()));
        }

        return new TransactionHistoryResponse(
                items,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.hasNext(),
                new TransactionHistoryResponse.Enrichment(
                        validated.includeStripeMetadata(),
                        partialFailure));
    }

    private String toMaskedCard(CardEntity card) {
        if (card == null || card.getLast4() == null) {
            return "**** **** **** ****";
        }
        return "**** **** **** " + card.getLast4();
    }

    private void assertOwnership(TransactionEntity tx, UUID userId) {
        if (tx.getUser() == null || tx.getUser().getId() == null || !userId.equals(tx.getUser().getId())) {
            log.error("Cross-user transaction visibility detected in history query. requesterUserId={}, transactionId={}, transactionUserId={}",
                    userId,
                    tx.getId(),
                    tx.getUser() == null ? null : tx.getUser().getId());
            throw new ForbiddenOperationException("Transaction visibility scope violation");
        }
    }

    private StripeEnrichmentSafetyResult sanitizeAndValidateMetadata(
            TransactionEntity tx,
            StripeLedgerEnrichmentPort.StripeChargeMetadata metadata) {
        if (metadata.metadata() == null || metadata.metadata().isEmpty()) {
            return StripeEnrichmentSafetyResult.valid(Map.of());
        }

        Map<String, String> safe = new LinkedHashMap<>();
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
                    log.warn("Stripe metadata transaction_id mismatch. transactionId={}, stripeMetadataTransactionId={}",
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

        private static StripeEnrichmentSafetyResult empty() {
            return valid(Map.of());
        }
    }
}
