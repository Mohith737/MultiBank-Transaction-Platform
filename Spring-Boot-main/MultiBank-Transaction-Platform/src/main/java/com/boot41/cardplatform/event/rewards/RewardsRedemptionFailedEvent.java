package com.boot41.cardplatform.event.rewards;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RewardsRedemptionFailedEvent(
        UUID redemptionId,
        UUID userId,
        int pointsRequested,
        String reason,
        OffsetDateTime occurredAt) {
}
