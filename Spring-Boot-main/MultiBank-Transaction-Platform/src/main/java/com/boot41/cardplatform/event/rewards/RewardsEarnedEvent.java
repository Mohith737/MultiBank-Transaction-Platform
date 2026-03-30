package com.boot41.cardplatform.event.rewards;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RewardsEarnedEvent(
        UUID userId,
        UUID transactionId,
        String stripeEventId,
        int points,
        int balanceAfter,
        OffsetDateTime occurredAt) {
}
