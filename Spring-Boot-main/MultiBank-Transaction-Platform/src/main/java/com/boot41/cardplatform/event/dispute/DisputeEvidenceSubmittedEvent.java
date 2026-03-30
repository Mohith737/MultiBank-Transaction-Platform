package com.boot41.cardplatform.event.dispute;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DisputeEvidenceSubmittedEvent(
        UUID disputeId,
        UUID userId,
        String stripeDisputeId,
        OffsetDateTime occurredAt) {
}
