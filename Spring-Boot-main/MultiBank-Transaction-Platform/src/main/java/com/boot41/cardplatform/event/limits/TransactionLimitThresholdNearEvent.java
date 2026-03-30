package com.boot41.cardplatform.event.limits;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionLimitThresholdNearEvent(
        UUID transactionId,
        UUID userId,
        String dimension,
        BigDecimal usedAmount,
        BigDecimal limitAmount,
        int thresholdPercent,
        String currency,
        OffsetDateTime occurredAt) {
}
