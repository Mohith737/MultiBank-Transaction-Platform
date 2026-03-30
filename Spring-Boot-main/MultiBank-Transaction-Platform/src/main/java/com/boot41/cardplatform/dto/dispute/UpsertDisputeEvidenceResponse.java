package com.boot41.cardplatform.dto.dispute;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Dispute evidence update response")
public record UpsertDisputeEvidenceResponse(
        UUID disputeId,
        String status,
        OffsetDateTime evidenceUpdatedAt) {
}
