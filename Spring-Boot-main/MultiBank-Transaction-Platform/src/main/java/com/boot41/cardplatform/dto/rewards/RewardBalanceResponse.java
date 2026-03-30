package com.boot41.cardplatform.dto.rewards;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RewardBalanceResponse(
        UUID userId,
        int availablePoints,
        int pendingPoints,
        OffsetDateTime lastUpdatedAt) {
}
