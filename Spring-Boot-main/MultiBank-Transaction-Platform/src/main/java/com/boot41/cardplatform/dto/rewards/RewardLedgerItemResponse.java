package com.boot41.cardplatform.dto.rewards;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RewardLedgerItemResponse(
        UUID entryId,
        String type,
        int points,
        String referenceType,
        String referenceId,
        String description,
        OffsetDateTime createdAt) {
}
