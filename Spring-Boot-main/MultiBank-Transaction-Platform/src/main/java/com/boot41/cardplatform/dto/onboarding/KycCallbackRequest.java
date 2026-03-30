package com.boot41.cardplatform.dto.onboarding;

import com.boot41.cardplatform.entity.onboarding.KycStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "KYC provider callback payload")
public record KycCallbackRequest(
        @NotBlank @Schema(example = "mock_kyc_123") String providerRefId,
        @NotNull @Schema(example = "9a218596-8a10-45bc-8a4f-c5a8a726a6fd") UUID userExternalId,
        @NotNull @Schema(example = "APPROVED") KycStatus status,
        @Schema(example = "12") Integer riskScore,
        @Schema(example = "document_blur") String reason,
        @NotNull @Schema(example = "2026-03-01T10:12:43Z") OffsetDateTime eventTime) {
}
