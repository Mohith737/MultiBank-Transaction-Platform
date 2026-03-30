package com.boot41.cardplatform.dto.dispute;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Dispute evidence submission response")
public record SubmitDisputeEvidenceResponse(
        UUID disputeId,
        String stripeDisputeId,
        String status,
        OffsetDateTime submittedAt) {
}
