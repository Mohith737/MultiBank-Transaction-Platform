package com.boot41.cardplatform.event.rewards;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RewardsRedemptionCompletedEvent(
        UUID redemptionId,
        UUID userId,
        int pointsDebited,
        int balanceAfter,
        OffsetDateTime occurredAt) {
}
