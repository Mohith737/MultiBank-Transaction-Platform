package com.boot41.cardplatform.event.rewards;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RewardsRedemptionRequestedEvent(
        UUID redemptionId,
        UUID userId,
        int pointsRequested,
        String checkoutReference,
        OffsetDateTime occurredAt) {
}
