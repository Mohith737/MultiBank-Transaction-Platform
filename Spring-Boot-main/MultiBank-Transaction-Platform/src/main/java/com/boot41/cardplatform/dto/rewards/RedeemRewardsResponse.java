package com.boot41.cardplatform.dto.rewards;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RedeemRewardsResponse(
        UUID redemptionId,
        String status,
        int pointsDebited,
        int remainingPoints,
        OffsetDateTime processedAt) {
}
