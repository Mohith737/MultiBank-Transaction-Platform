package com.boot41.cardplatform.event.limits;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record LimitsConfigUpdatedEvent(
        UUID userId,
        String currency,
        BigDecimal perTransactionLimit,
        BigDecimal dailyLimit,
        BigDecimal monthlyLimit,
        boolean enabled,
        OffsetDateTime occurredAt) {
}
