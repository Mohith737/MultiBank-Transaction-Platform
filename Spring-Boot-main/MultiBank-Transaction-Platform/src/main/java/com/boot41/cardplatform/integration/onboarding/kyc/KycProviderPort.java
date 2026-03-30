package com.boot41.cardplatform.integration.onboarding.kyc;

import java.util.UUID;

public interface KycProviderPort {
    void submitForVerification(UUID userId, UUID kycCaseId);
}
