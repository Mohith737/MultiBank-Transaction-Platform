package com.boot41.cardplatform.dto.dispute;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Draft dispute evidence")
public record UpsertDisputeEvidenceRequest(
        @Size(max = 5000) @Schema(example = "Monthly subscription") String productDescription,
        @Size(max = 5000) @Schema(example = "Customer contacted support on 2026-03-01") String customerCommunication,
        @Size(max = 5000) @Schema(example = "No refund after 7 days") String refundPolicy,
        @Size(max = 120) @Schema(example = "TRK123456") String shippingTrackingNumber,
        @Size(max = 5000) @Schema(example = "Additional supporting context") String uncategorizedText) {
}
