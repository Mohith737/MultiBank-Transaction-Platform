package com.boot41.cardplatform.service.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.dto.ledger.TransactionHistoryRequest;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import com.boot41.cardplatform.exception.ForbiddenOperationException;
import com.boot41.cardplatform.integration.stripe.ledger.StripeLedgerEnrichmentPort;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class LedgerQueryServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private CardRepository cardRepository;

    @Mock
    private TransactionSpecificationFactory transactionSpecificationFactory;

    @Mock
    private LedgerQueryValidator ledgerQueryValidator;

    @Mock
    private StripeLedgerEnrichmentPort stripeLedgerEnrichmentPort;

    @InjectMocks
    private LedgerQueryService ledgerQueryService;

    @Test
    void getHistory_enrichmentEnabled_returnsEnrichedItems() {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        LedgerQueryValidator.ValidatedHistoryQuery validated = new LedgerQueryValidator.ValidatedHistoryQuery(
                0,
                20,
                null,
                null,
                null,
                null,
                null,
                null,
                cardId,
                null,
                true);

        TransactionEntity tx = new TransactionEntity();
        tx.setId(UUID.randomUUID());
        tx.setAmount(BigDecimal.valueOf(100));
        tx.setCurrency("USD");
        tx.setStatus(TransactionStatus.AUTHORIZED);
        tx.setMerchantName("Acme");
        tx.setMerchantMcc("5411");
        tx.setMerchantCountry("US");
        tx.setCreatedAt(OffsetDateTime.now());
        tx.setStripePaymentIntentId("pi_123");
        UserEntity owner = new UserEntity();
        owner.setId(userId);
        tx.setUser(owner);

        CardEntity card = new CardEntity();
        card.setLast4("4242");
        tx.setCard(card);

        when(ledgerQueryValidator.validateHistory(any())).thenReturn(validated);
        when(cardRepository.findByIdAndUser_Id(cardId, userId)).thenReturn(Optional.of(new CardEntity()));
        when(transactionSpecificationFactory.forLedger(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn((root, query, cb) -> cb.conjunction());
        when(transactionRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tx)));
        when(stripeLedgerEnrichmentPort.enrichByPaymentIntentIds(List.of("pi_123")))
                .thenReturn(new StripeLedgerEnrichmentPort.EnrichmentResult(
                        Map.of("pi_123", new StripeLedgerEnrichmentPort.StripeChargeMetadata(
                                "pi_123",
                                "ch_123",
                                Map.of("transaction_id", tx.getId().toString()))),
                        false));

        var response = ledgerQueryService.getHistory(userId, new TransactionHistoryRequest(
                0,
                20,
                null,
                null,
                null,
                null,
                null,
                null,
                cardId,
                null,
                true));

        assertEquals(1, response.content().size());
        assertEquals("AUTHORIZED", response.content().get(0).status());
        assertNotNull(response.content().get(0).stripe());
        assertEquals("ch_123", response.content().get(0).stripe().chargeId());
    }

    @Test
    void getHistory_enrichmentTransactionIdMismatch_dropsStripeObject() {
        UUID userId = UUID.randomUUID();

        LedgerQueryValidator.ValidatedHistoryQuery validated = new LedgerQueryValidator.ValidatedHistoryQuery(
                0,
                20,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                true);

        TransactionEntity tx = new TransactionEntity();
        tx.setId(UUID.randomUUID());
        tx.setAmount(BigDecimal.valueOf(50));
        tx.setCurrency("USD");
        tx.setStatus(TransactionStatus.AUTHORIZED);
        tx.setMerchantName("Mismatch Merchant");
        tx.setMerchantMcc("5411");
        tx.setMerchantCountry("US");
        tx.setCreatedAt(OffsetDateTime.now());
        tx.setStripePaymentIntentId("pi_mismatch");
        UserEntity owner = new UserEntity();
        owner.setId(userId);
        tx.setUser(owner);

        when(ledgerQueryValidator.validateHistory(any())).thenReturn(validated);
        when(transactionSpecificationFactory.forLedger(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn((root, query, cb) -> cb.conjunction());
        when(transactionRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tx)));
        when(stripeLedgerEnrichmentPort.enrichByPaymentIntentIds(List.of("pi_mismatch")))
                .thenReturn(new StripeLedgerEnrichmentPort.EnrichmentResult(
                        Map.of("pi_mismatch", new StripeLedgerEnrichmentPort.StripeChargeMetadata(
                                "pi_mismatch",
                                "ch_mismatch",
                                Map.of("transaction_id", UUID.randomUUID().toString()))),
                        false));

        var response = ledgerQueryService.getHistory(
                userId,
                new TransactionHistoryRequest(0, 20, null, null, null, null, null, null, null, null, true));

        assertEquals(1, response.content().size());
        assertNull(response.content().get(0).stripe());
        assertTrue(response.enrichment().partialFailure());
    }

    @Test
    void getHistory_cardOwnershipMismatch_throwsForbidden() {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        LedgerQueryValidator.ValidatedHistoryQuery validated = new LedgerQueryValidator.ValidatedHistoryQuery(
                0,
                20,
                null,
                null,
                null,
                null,
                null,
                null,
                cardId,
                null,
                false);

        when(ledgerQueryValidator.validateHistory(any())).thenReturn(validated);
        when(cardRepository.findByIdAndUser_Id(cardId, userId)).thenReturn(Optional.empty());

        assertThrows(ForbiddenOperationException.class, () -> ledgerQueryService.getHistory(userId, new TransactionHistoryRequest(
                0,
                20,
                null,
                null,
                null,
                null,
                null,
                null,
                cardId,
                null,
                false)));
    }

    @Test
    void getHistory_repositoryReturnsForeignUser_throwsForbidden() {
        UUID requestUserId = UUID.randomUUID();
        UUID foreignUserId = UUID.randomUUID();

        LedgerQueryValidator.ValidatedHistoryQuery validated = new LedgerQueryValidator.ValidatedHistoryQuery(
                0,
                20,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false);

        TransactionEntity tx = new TransactionEntity();
        tx.setId(UUID.randomUUID());
        tx.setStatus(TransactionStatus.AUTHORIZED);
        tx.setAmount(BigDecimal.valueOf(100));
        tx.setCurrency("USD");
        tx.setMerchantName("Acme");
        tx.setMerchantMcc("5411");
        tx.setMerchantCountry("US");
        tx.setCreatedAt(OffsetDateTime.now());
        UserEntity foreignUser = new UserEntity();
        foreignUser.setId(foreignUserId);
        tx.setUser(foreignUser);

        when(ledgerQueryValidator.validateHistory(any())).thenReturn(validated);
        when(transactionSpecificationFactory.forLedger(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn((root, query, cb) -> cb.conjunction());
        when(transactionRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tx)));

        assertThrows(ForbiddenOperationException.class, () -> ledgerQueryService.getHistory(
                requestUserId,
                new TransactionHistoryRequest(0, 20, null, null, null, null, null, null, null, null, false)));
    }
}
