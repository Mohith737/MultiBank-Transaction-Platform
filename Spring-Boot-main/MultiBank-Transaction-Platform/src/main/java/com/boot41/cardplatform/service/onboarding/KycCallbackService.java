package com.boot41.cardplatform.service.onboarding;

import com.boot41.cardplatform.exception.IdempotencyConflictException;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.exception.UnauthorizedWebhookException;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.security.WebhookSignatureVerifier;
import com.boot41.cardplatform.dto.onboarding.AcceptResponse;
import com.boot41.cardplatform.dto.onboarding.KycCallbackRequest;
import com.boot41.cardplatform.entity.onboarding.KycStatus;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.event.onboarding.KycApprovedEvent;
import com.boot41.cardplatform.event.onboarding.UserActivatedEvent;
import com.boot41.cardplatform.entity.onboarding.KycCaseEntity;
import com.boot41.cardplatform.repository.onboarding.KycCaseRepository;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.entity.onboarding.WebhookEventEntity;
import com.boot41.cardplatform.repository.onboarding.WebhookEventRepository;
import java.time.OffsetDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class KycCallbackService {

    private static final String SOURCE = "KYC_PROVIDER";

    private final WebhookSignatureVerifier webhookSignatureVerifier;
    private final WebhookEventRepository webhookEventRepository;
    private final IdempotencyService idempotencyService;
    private final UserRepository userRepository;
    private final KycCaseRepository kycCaseRepository;
    private final OutboxService outboxService;

    @Transactional
    public AcceptResponse handleExternalCallback(
            KycCallbackRequest request,
            String eventId,
            String signature,
            String rawPayload) {
        if (!webhookSignatureVerifier.verify(rawPayload, signature)) {
            throw new UnauthorizedWebhookException("Invalid webhook signature");
        }
        return handleCallbackInternal(request, eventId, SOURCE, rawPayload);
    }

    @Transactional
    public AcceptResponse handleMockCallback(
            KycCallbackRequest request,
            String eventId,
            String rawPayload) {
        String signedPayload = webhookSignatureVerifier.sign(rawPayload);
        return handleExternalCallback(request, eventId, signedPayload, rawPayload);
    }

    private AcceptResponse handleCallbackInternal(
            KycCallbackRequest request,
            String eventId,
            String source,
            String rawPayload) {

        String payloadHash = idempotencyService.hash(rawPayload);
        Optional<WebhookEventEntity> existing = webhookEventRepository.findBySourceAndEventId(source, eventId);
        if (existing.isPresent()) {
            WebhookEventEntity event = existing.get();
            if (!event.getPayloadHash().equals(payloadHash)) {
                throw new IdempotencyConflictException("Webhook event id reused with a different payload");
            }
            return new AcceptResponse(true);
        }

        WebhookEventEntity event = new WebhookEventEntity();
        event.setSource(source);
        event.setEventId(eventId);
        event.setPayloadHash(payloadHash);
        event.setStatus("RECEIVED");
        webhookEventRepository.save(event);

        UserEntity user = userRepository.findById(request.userExternalId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found for callback"));

        KycCaseEntity kycCase = kycCaseRepository.findByProviderRefId(request.providerRefId())
                .orElseThrow(() -> new ResourceNotFoundException("KYC case not found for callback"));

        if (!kycCase.getUser().getId().equals(user.getId())) {
            throw new ResourceNotFoundException("KYC case not found for callback");
        }

        kycCase.setStatus(request.status());
        kycCase.setRiskScore(request.riskScore());
        kycCase.setFailureReason(request.reason());
        kycCase.setResolvedAt(request.eventTime());

        if (request.status() == KycStatus.APPROVED) {
            user.setStatus(UserStatus.ACTIVE);
            outboxService.publish(
                    "kyc.approved.v1",
                    kycCase.getId().toString(),
                    new KycApprovedEvent(user.getId(), kycCase.getId(), request.providerRefId(), OffsetDateTime.now()));

            outboxService.publish(
                    "user.activated.v1",
                    user.getId().toString(),
                    new UserActivatedEvent(user.getId(), OffsetDateTime.now()));
        }

        userRepository.save(user);
        kycCaseRepository.save(kycCase);

        event.setStatus("PROCESSED");
        webhookEventRepository.save(event);

        log.info("KYC callback processed for userId={}, status={}", user.getId(), request.status());
        return new AcceptResponse(true);
    }
}
