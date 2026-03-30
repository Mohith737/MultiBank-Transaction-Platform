package com.boot41.cardplatform.integration.onboarding.kyc.mock;

import com.boot41.cardplatform.integration.onboarding.kyc.KycProviderPort;
import com.boot41.cardplatform.dto.onboarding.KycCallbackRequest;
import com.boot41.cardplatform.service.onboarding.KycCallbackService;
import com.boot41.cardplatform.entity.onboarding.KycStatus;
import com.boot41.cardplatform.entity.onboarding.KycCaseEntity;
import com.boot41.cardplatform.repository.onboarding.KycCaseRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.Executor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class MockKycProviderAdapter implements KycProviderPort {

    private final KycCaseRepository kycCaseRepository;
    private final KycCallbackService kycCallbackService;
    private final ObjectMapper objectMapper;

    @Qualifier("kycTaskExecutor")
    private final Executor kycTaskExecutor;

    @Value("${app.kyc.mock-callback-delay-ms:1000}")
    private long callbackDelayMs;

    @Override
    public void submitForVerification(UUID userId, UUID kycCaseId) {
        kycTaskExecutor.execute(() -> processMockCallback(userId, kycCaseId));
    }

    private void processMockCallback(UUID userId, UUID kycCaseId) {
        try {
            Thread.sleep(callbackDelayMs);

            KycCaseEntity kycCase = kycCaseRepository.findById(kycCaseId)
                    .orElseThrow(() -> new IllegalStateException("KYC case not found for mock callback"));

            KycCallbackRequest request = new KycCallbackRequest(
                    kycCase.getProviderRefId(),
                    userId,
                    KycStatus.APPROVED,
                    0,
                    null,
                    OffsetDateTime.now());

            String eventId = "mock_evt_" + kycCaseId;
            String rawPayload = objectMapper.writeValueAsString(request);
            kycCallbackService.handleMockCallback(request, eventId, rawPayload);
            log.info("Mock KYC callback sent for userId={}", userId);
        } catch (Exception ex) {
            log.error("Mock KYC callback failed for userId={}", userId, ex);
        }
    }
}
