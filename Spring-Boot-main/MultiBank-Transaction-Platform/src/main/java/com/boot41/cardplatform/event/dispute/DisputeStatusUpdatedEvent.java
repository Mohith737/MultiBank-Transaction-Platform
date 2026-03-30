package com.boot41.cardplatform.event.dispute;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DisputeStatusUpdatedEvent(
        UUID disputeId,
        UUID userId,
        String stripeDisputeId,
        String status,
        OffsetDateTime occurredAt) {
}
