package com.boot41.cardplatform.service.dispute;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;

import com.boot41.cardplatform.dto.dispute.RaiseDisputeRequest;
import com.boot41.cardplatform.entity.dispute.DisputeReason;
import com.boot41.cardplatform.entity.dispute.DisputeStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.WebhookEventEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import com.boot41.cardplatform.exception.BusinessRuleViolationException;
import com.boot41.cardplatform.exception.DuplicateResourceException;
import com.boot41.cardplatform.exception.IdempotencyConflictException;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.stripe.dispute.StripeDisputePort;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.dispute.DisputeEvidenceRepository;
import com.boot41.cardplatform.repository.dispute.DisputeRepository;
import com.boot41.cardplatform.repository.dispute.DisputeStatusHistoryRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.onboarding.WebhookEventRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import com.boot41.cardplatform.security.StripeWebhookVerifier;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.model.Event;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DisputeServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private DisputeRepository disputeRepository;

    @Mock
    private DisputeEvidenceRepository disputeEvidenceRepository;

    @Mock
    private DisputeStatusHistoryRepository disputeStatusHistoryRepository;

    @Mock
    private WebhookEventRepository webhookEventRepository;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private StripeDisputePort stripeDisputePort;

    @Mock
    private StripeWebhookVerifier stripeWebhookVerifier;

    @Mock
    private OutboxService outboxService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @InjectMocks
    private DisputeService disputeService;

    private UUID userId;
    private UUID txId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        txId = UUID.randomUUID();
    }

    @Test
    void raiseDispute_whenActiveDisputeExists_throwsDuplicate() {
        RaiseDisputeRequest request = new RaiseDisputeRequest(
                txId,
                DisputeReason.FRAUDULENT,
                BigDecimal.valueOf(120.50),
                "USD",
                "duplicate");

        UserEntity user = new UserEntity();
        user.setId(userId);

        TransactionEntity tx = new TransactionEntity();
        tx.setId(txId);
        tx.setStatus(TransactionStatus.AUTHORIZED);
        tx.setAmount(BigDecimal.valueOf(120.50));
        tx.setCurrency("USD");
        tx.setStripePaymentIntentId("pi_test_1");

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(transactionRepository.findByIdAndUser_Id(txId, userId)).thenReturn(Optional.of(tx));
        when(disputeRepository.existsByTransaction_IdAndStatusNotIn(eq(txId), any())).thenReturn(true);

        assertThrows(
                DuplicateResourceException.class,
                () -> disputeService.raiseDispute(userId, request, "idem-dispute-1"));
    }

    @Test
    void submitEvidence_whenStripeDisputeNotLinked_throwsBusinessViolation() {
        UUID disputeId = UUID.randomUUID();

        com.boot41.cardplatform.entity.dispute.DisputeEntity dispute =
                new com.boot41.cardplatform.entity.dispute.DisputeEntity();
        dispute.setId(disputeId);
        dispute.setStatus(DisputeStatus.PENDING_EVIDENCE);
        dispute.setStripeDisputeId(null);

        when(idempotencyService.hash(anyString())).thenReturn(
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(disputeRepository.findByIdAndUser_Id(disputeId, userId)).thenReturn(Optional.of(dispute));

        assertThrows(
                BusinessRuleViolationException.class,
                () -> disputeService.submitEvidence(userId, disputeId, "idem-dispute-submit-1"));
    }

    @Test
    void submitEvidence_usesDisputeScopedIdempotencyScopeAndPayloadWithinColumnLimit() {
        UUID disputeId = UUID.randomUUID();

        com.boot41.cardplatform.entity.dispute.DisputeEntity dispute =
                new com.boot41.cardplatform.entity.dispute.DisputeEntity();
        dispute.setId(disputeId);
        dispute.setStatus(DisputeStatus.PENDING_EVIDENCE);
        dispute.setStripeDisputeId(null);

        when(idempotencyService.hash(anyString())).thenReturn(
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(disputeRepository.findByIdAndUser_Id(disputeId, userId)).thenReturn(Optional.of(dispute));

        assertThrows(
                BusinessRuleViolationException.class,
                () -> disputeService.submitEvidence(userId, disputeId, "idem-dispute-submit-2"));

        ArgumentCaptor<String> scopeCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(idempotencyService, times(1))
                .begin(scopeCaptor.capture(), eq("idem-dispute-submit-2"), payloadCaptor.capture());

        String scope = scopeCaptor.getValue();
        String payload = payloadCaptor.getValue();

        String scopePrefix = "DISPUTE_SUBMIT:" + userId + ":";
        org.junit.jupiter.api.Assertions.assertTrue(scope.startsWith(scopePrefix));
        org.junit.jupiter.api.Assertions.assertEquals(64, scope.length());
        org.junit.jupiter.api.Assertions.assertEquals("{\"disputeId\":\"" + disputeId + "\"}", payload);
    }

    @Test
    void submitEvidence_sameKeyDifferentDisputes_useDifferentIdempotencyScopes() {
        UUID disputeIdOne = UUID.randomUUID();
        UUID disputeIdTwo = UUID.randomUUID();

        com.boot41.cardplatform.entity.dispute.DisputeEntity disputeOne =
                new com.boot41.cardplatform.entity.dispute.DisputeEntity();
        disputeOne.setId(disputeIdOne);
        disputeOne.setStatus(DisputeStatus.PENDING_EVIDENCE);
        disputeOne.setStripeDisputeId(null);

        com.boot41.cardplatform.entity.dispute.DisputeEntity disputeTwo =
                new com.boot41.cardplatform.entity.dispute.DisputeEntity();
        disputeTwo.setId(disputeIdTwo);
        disputeTwo.setStatus(DisputeStatus.PENDING_EVIDENCE);
        disputeTwo.setStripeDisputeId(null);

        when(idempotencyService.hash(anyString()))
                .thenReturn(
                        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                        "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(disputeRepository.findByIdAndUser_Id(disputeIdOne, userId)).thenReturn(Optional.of(disputeOne));
        when(disputeRepository.findByIdAndUser_Id(disputeIdTwo, userId)).thenReturn(Optional.of(disputeTwo));

        assertThrows(
                BusinessRuleViolationException.class,
                () -> disputeService.submitEvidence(userId, disputeIdOne, "idem-same-key"));
        assertThrows(
                BusinessRuleViolationException.class,
                () -> disputeService.submitEvidence(userId, disputeIdTwo, "idem-same-key"));

        ArgumentCaptor<String> scopeCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(idempotencyService, times(2))
                .begin(scopeCaptor.capture(), eq("idem-same-key"), payloadCaptor.capture());

        List<String> scopes = scopeCaptor.getAllValues();
        List<String> payloads = payloadCaptor.getAllValues();

        org.junit.jupiter.api.Assertions.assertEquals(2, scopes.size());
        org.junit.jupiter.api.Assertions.assertNotEquals(scopes.get(0), scopes.get(1));
        org.junit.jupiter.api.Assertions.assertEquals("{\"disputeId\":\"" + disputeIdOne + "\"}", payloads.get(0));
        org.junit.jupiter.api.Assertions.assertEquals("{\"disputeId\":\"" + disputeIdTwo + "\"}", payloads.get(1));
    }

    @Test
    void handleStripeWebhook_whenSameEventIdDifferentPayloadHash_throwsConflict() {
        String rawPayload = "{\"id\":\"evt_1\"}";
        Event event = mock(Event.class);
        when(event.getId()).thenReturn("evt_1");

        WebhookEventEntity existing = new WebhookEventEntity();
        existing.setSource("STRIPE");
        existing.setEventId("evt_1");
        existing.setPayloadHash("hash-old");
        existing.setStatus("PROCESSED");

        when(stripeWebhookVerifier.verifyAndConstruct(rawPayload, "sig")).thenReturn(event);
        when(idempotencyService.hash(rawPayload)).thenReturn("hash-new");
        when(webhookEventRepository.findBySourceAndEventId("STRIPE", "evt_1")).thenReturn(Optional.of(existing));

        assertThrows(
                IdempotencyConflictException.class,
                () -> disputeService.handleStripeWebhook("sig", rawPayload));

        verify(webhookEventRepository).findBySourceAndEventId("STRIPE", "evt_1");
    }
}
