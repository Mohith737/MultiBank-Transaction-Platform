package com.boot41.cardplatform.service.onboarding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.exception.IdempotencyConflictException;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.security.WebhookSignatureVerifier;
import com.boot41.cardplatform.dto.onboarding.AcceptResponse;
import com.boot41.cardplatform.dto.onboarding.KycCallbackRequest;
import com.boot41.cardplatform.entity.onboarding.KycCaseEntity;
import com.boot41.cardplatform.entity.onboarding.KycStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.repository.onboarding.KycCaseRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.entity.onboarding.WebhookEventEntity;
import com.boot41.cardplatform.repository.onboarding.WebhookEventRepository;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class KycCallbackServiceTest {

    @Mock
    private WebhookSignatureVerifier webhookSignatureVerifier;

    @Mock
    private WebhookEventRepository webhookEventRepository;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private KycCaseRepository kycCaseRepository;

    @Mock
    private OutboxService outboxService;

    @InjectMocks
    private KycCallbackService kycCallbackService;

    @BeforeEach
    void setUp() {
        kycCallbackService = new KycCallbackService(
                webhookSignatureVerifier,
                webhookEventRepository,
                idempotencyService,
                userRepository,
                kycCaseRepository,
                outboxService);
    }

    @Test
    void callback_sameEventIdDifferentPayloadHash_throwsConflict() {
        KycCallbackRequest request = new KycCallbackRequest(
                "ref-1",
                UUID.randomUUID(),
                KycStatus.APPROVED,
                0,
                null,
                OffsetDateTime.now());

        WebhookEventEntity existing = new WebhookEventEntity();
        existing.setSource("KYC_PROVIDER");
        existing.setEventId("evt-1");
        existing.setPayloadHash("hash-a");

        when(webhookSignatureVerifier.verify(any(), any())).thenReturn(true);
        when(idempotencyService.hash(any())).thenReturn("hash-b");
        when(webhookEventRepository.findBySourceAndEventId("KYC_PROVIDER", "evt-1"))
                .thenReturn(Optional.of(existing));

        assertThrows(
                IdempotencyConflictException.class,
                () -> kycCallbackService.handleExternalCallback(request, "evt-1", "sig", "raw"));
    }

    @Test
    void callback_userAndProviderRefBelongToDifferentUsers_throwsNotFound() {
        UUID requestUserId = UUID.randomUUID();
        UUID kycUserId = UUID.randomUUID();
        KycCallbackRequest request = new KycCallbackRequest(
                "ref-2",
                requestUserId,
                KycStatus.APPROVED,
                5,
                null,
                OffsetDateTime.now());

        UserEntity requestUser = new UserEntity();
        requestUser.setId(requestUserId);
        requestUser.setStatus(UserStatus.PENDING_KYC);

        UserEntity kycUser = new UserEntity();
        kycUser.setId(kycUserId);

        KycCaseEntity kycCase = new KycCaseEntity();
        kycCase.setId(UUID.randomUUID());
        kycCase.setUser(kycUser);
        kycCase.setProviderRefId("ref-2");
        kycCase.setStatus(KycStatus.PENDING);

        when(webhookSignatureVerifier.verify(any(), any())).thenReturn(true);
        when(idempotencyService.hash(any())).thenReturn("hash-c");
        when(webhookEventRepository.findBySourceAndEventId("KYC_PROVIDER", "evt-2")).thenReturn(Optional.empty());
        when(userRepository.findById(requestUserId)).thenReturn(Optional.of(requestUser));
        when(kycCaseRepository.findByProviderRefId("ref-2")).thenReturn(Optional.of(kycCase));

        assertThrows(
                ResourceNotFoundException.class,
                () -> kycCallbackService.handleExternalCallback(request, "evt-2", "sig", "raw"));

        verify(userRepository, never()).save(any());
        verify(kycCaseRepository, never()).save(any());
        verify(outboxService, never()).publish(any(), any(), any());
    }

    @Test
    void callback_approvedAndLinkedUser_activatesUserAndMarksProcessed() {
        UUID userId = UUID.randomUUID();
        KycCallbackRequest request = new KycCallbackRequest(
                "ref-3",
                userId,
                KycStatus.APPROVED,
                12,
                null,
                OffsetDateTime.now());

        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.PENDING_KYC);

        KycCaseEntity kycCase = new KycCaseEntity();
        kycCase.setId(UUID.randomUUID());
        kycCase.setUser(user);
        kycCase.setProviderRefId("ref-3");
        kycCase.setStatus(KycStatus.PENDING);

        when(webhookSignatureVerifier.verify(any(), any())).thenReturn(true);
        when(idempotencyService.hash(any())).thenReturn("hash-d");
        when(webhookEventRepository.findBySourceAndEventId("KYC_PROVIDER", "evt-3")).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(kycCaseRepository.findByProviderRefId("ref-3")).thenReturn(Optional.of(kycCase));
        when(webhookEventRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(kycCaseRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        AcceptResponse response = kycCallbackService.handleExternalCallback(request, "evt-3", "sig", "raw");

        assertTrue(response.accepted());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertEquals(KycStatus.APPROVED, kycCase.getStatus());
        assertEquals(12, kycCase.getRiskScore());
        verify(outboxService).publish(eq("kyc.approved.v1"), eq(kycCase.getId().toString()), any());
        verify(outboxService).publish(eq("user.activated.v1"), eq(userId.toString()), any());
    }
}
