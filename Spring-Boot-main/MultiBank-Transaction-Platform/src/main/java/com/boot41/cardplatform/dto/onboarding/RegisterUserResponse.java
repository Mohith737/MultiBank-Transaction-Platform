package com.boot41.cardplatform.dto.onboarding;

import com.boot41.cardplatform.entity.onboarding.KycStatus;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(description = "Registration response")
public record RegisterUserResponse(
        @Schema(example = "9a218596-8a10-45bc-8a4f-c5a8a726a6fd") UUID userId,
        @Schema(example = "PENDING_KYC") UserStatus status,
        @Schema(example = "PENDING") KycStatus kycStatus,
        @Schema(example = "cus_12345") String stripeCustomerId,
        @Schema(example = "Registration accepted. KYC verification in progress.") String message) {
}
