package com.boot41.cardplatform.event.dispute;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DisputeEvidenceUpdatedEvent(
        UUID disputeId,
        UUID userId,
        OffsetDateTime occurredAt) {
}
