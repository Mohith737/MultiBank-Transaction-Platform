package com.boot41.cardplatform.service.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.dto.ledger.CreateStatementExportRequest;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.ledger.StatementExportEntity;
import com.boot41.cardplatform.entity.ledger.StatementExportFormat;
import com.boot41.cardplatform.entity.ledger.StatementExportStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.stripe.ledger.StripeLedgerEnrichmentPort;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.ledger.StatementExportRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class StatementExportServiceTest {

    @Mock
    private StatementExportRepository statementExportRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CardRepository cardRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private TransactionSpecificationFactory transactionSpecificationFactory;

    @Mock
    private LedgerQueryValidator ledgerQueryValidator;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private OutboxService outboxService;

    @Mock
    private StripeLedgerEnrichmentPort stripeLedgerEnrichmentPort;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @InjectMocks
    private StatementExportService statementExportService;

    @BeforeEach
    void setUp() throws Exception {
        setField("exportDir", "/tmp/cardplatform-exports-test");
        setField("downloadTokenTtlSeconds", 900L);
        setField("fileExpiryHours", 24L);
        setField("exportPageSize", 100);
    }

    @Test
    void createExport_queuesJob_andReturnsAcceptedPayload() {
        UUID userId = UUID.randomUUID();

        CreateStatementExportRequest request = new CreateStatementExportRequest(
                StatementExportFormat.CSV,
                new CreateStatementExportRequest.Filters(
                        OffsetDateTime.now().minusDays(7),
                        OffsetDateTime.now(),
                        java.util.List.of(),
                        null,
                        null,
                        "USD",
                        null,
                        "acme"),
                false);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(ledgerQueryValidator.validateExportFilters(any())).thenReturn(new LedgerQueryValidator.ValidatedExportFilters(
                request.filters().fromDate(),
                request.filters().toDate(),
                request.filters().status(),
                null,
                null,
                "USD",
                null,
                "acme"));

        UserEntity user = new UserEntity();
        user.setId(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(statementExportRepository.save(any())).thenAnswer(invocation -> {
            StatementExportEntity entity = invocation.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(UUID.randomUUID());
            }
            if (entity.getRequestedAt() == null) {
                entity.setRequestedAt(OffsetDateTime.now());
            }
            return entity;
        });

        var response = statementExportService.createExport(userId, request, "idem-exp-1");

        assertNotNull(response.exportId());
        assertEquals(StatementExportStatus.QUEUED.name(), response.status());
    }

    @Test
    void getExportStatus_completed_generatesDownloadToken() {
        UUID userId = UUID.randomUUID();
        UUID exportId = UUID.randomUUID();

        StatementExportEntity export = new StatementExportEntity();
        export.setId(exportId);
        UserEntity user = new UserEntity();
        user.setId(userId);
        export.setUser(user);
        export.setFormat(StatementExportFormat.CSV);
        export.setStatus(StatementExportStatus.COMPLETED);
        export.setFileUri("/tmp/cardplatform-exports-test/statement.csv");
        export.setFileName("statement.csv");
        export.setExpiresAt(OffsetDateTime.now().plusHours(1));

        when(statementExportRepository.findByIdAndUser_Id(exportId, userId)).thenReturn(Optional.of(export));
        when(idempotencyService.hash(any())).thenReturn("hashed");
        when(statementExportRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var response = statementExportService.getExportStatus(userId, exportId);

        assertEquals("COMPLETED", response.status());
        assertNotNull(response.downloadToken());
        assertNotNull(response.downloadPath());
    }

    @Test
    void processOneExport_foreignUserTransaction_marksFailed() {
        UUID exportId = UUID.randomUUID();
        UUID ownerUserId = UUID.randomUUID();
        UUID foreignUserId = UUID.randomUUID();

        StatementExportEntity export = new StatementExportEntity();
        export.setId(exportId);
        export.setStatus(StatementExportStatus.PROCESSING);
        export.setFormat(StatementExportFormat.CSV);
        export.setFiltersJson(objectMapper.valueToTree(new LedgerQueryValidator.ValidatedExportFilters(
                null, null, List.of(), null, null, "USD", null, null)));

        UserEntity owner = buildUser(ownerUserId, "owner@example.com", "+15550000001");
        export.setUser(owner);

        UserEntity foreignUser = buildUser(foreignUserId, "foreign@example.com", "+15550000002");
        CardEntity card = new CardEntity();
        card.setLast4("4242");
        card.setUser(foreignUser);

        TransactionEntity tx = new TransactionEntity();
        tx.setId(UUID.randomUUID());
        tx.setUser(foreignUser);
        tx.setCard(card);
        tx.setAmount(BigDecimal.valueOf(11));
        tx.setCurrency("USD");
        tx.setStatus(TransactionStatus.AUTHORIZED);
        tx.setMerchantName("Acme");
        tx.setMerchantMcc("5411");
        tx.setMerchantCountry("US");
        tx.setCreatedAt(OffsetDateTime.now());

        when(statementExportRepository.findById(exportId)).thenReturn(Optional.of(export));
        when(transactionSpecificationFactory.forLedger(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn((root, query, cb) -> cb.conjunction());
        when(transactionRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tx)));
        when(statementExportRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        statementExportService.processOneExport(exportId);

        assertEquals(StatementExportStatus.FAILED, export.getStatus());
        verify(outboxService).publish(eq("ledger.statement.export.failed.v1"), eq(exportId.toString()), any());
    }

    @Test
    void processOneExport_enrichmentTransactionIdMismatch_blanksChargeIdAndMetadata() throws Exception {
        UUID exportId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        StatementExportEntity export = new StatementExportEntity();
        export.setId(exportId);
        export.setStatus(StatementExportStatus.PROCESSING);
        export.setFormat(StatementExportFormat.CSV);
        export.setIncludeStripeMetadata(true);
        export.setFiltersJson(objectMapper.valueToTree(new LedgerQueryValidator.ValidatedExportFilters(
                null, null, List.of(), null, null, "USD", null, null)));

        UserEntity owner = buildUser(userId, "owner@example.com", "+15550000001");
        export.setUser(owner);

        CardEntity card = new CardEntity();
        card.setLast4("4242");
        card.setUser(owner);

        TransactionEntity tx = new TransactionEntity();
        tx.setId(UUID.randomUUID());
        tx.setUser(owner);
        tx.setCard(card);
        tx.setAmount(BigDecimal.valueOf(25));
        tx.setCurrency("USD");
        tx.setStatus(TransactionStatus.AUTHORIZED);
        tx.setMerchantName("Acme");
        tx.setMerchantMcc("5411");
        tx.setMerchantCountry("US");
        tx.setCreatedAt(OffsetDateTime.now());
        tx.setStripePaymentIntentId("pi_safe_test");

        when(statementExportRepository.findById(exportId)).thenReturn(Optional.of(export));
        when(transactionSpecificationFactory.forLedger(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn((root, query, cb) -> cb.conjunction());
        when(transactionRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tx)));
        when(stripeLedgerEnrichmentPort.enrichByPaymentIntentIds(List.of("pi_safe_test")))
                .thenReturn(new StripeLedgerEnrichmentPort.EnrichmentResult(
                        Map.of("pi_safe_test", new StripeLedgerEnrichmentPort.StripeChargeMetadata(
                                "pi_safe_test",
                                "ch_should_not_leak",
                                Map.of("transaction_id", UUID.randomUUID().toString(), "user_id", "foreign-user"))),
                        false));
        when(statementExportRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        statementExportService.processOneExport(exportId);

        assertEquals(StatementExportStatus.COMPLETED, export.getStatus());
        List<String> lines = Files.readAllLines(Path.of(export.getFileUri()));
        assertEquals(2, lines.size());
        String row = lines.get(1);
        assertTrue(row.contains("\"pi_safe_test\""));
        assertTrue(row.contains(",\"\",\"\""));
        assertFalse(row.contains("ch_should_not_leak"));
    }

    private UserEntity buildUser(UUID id, String email, String phone) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setFullName("Test User");
        user.setEmail(email);
        user.setPhone(phone);
        user.setPasswordHash("hashed");
        user.setDateOfBirth(LocalDate.of(1990, 1, 1));
        user.setCountryCode("US");
        user.setStripeCustomerId("cus_test_" + id.toString().substring(0, 8));
        user.setStatus(com.boot41.cardplatform.entity.onboarding.UserStatus.ACTIVE);
        return user;
    }

    private void setField(String fieldName, Object value) throws Exception {
        Field field = StatementExportService.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(statementExportService, value);
    }
}
