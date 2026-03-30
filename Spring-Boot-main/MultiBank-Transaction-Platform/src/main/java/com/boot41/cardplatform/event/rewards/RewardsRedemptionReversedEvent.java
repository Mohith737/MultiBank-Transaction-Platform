package com.boot41.cardplatform.event.rewards;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RewardsRedemptionReversedEvent(
        UUID redemptionId,
        UUID userId,
        int pointsRestored,
        OffsetDateTime occurredAt) {
}
