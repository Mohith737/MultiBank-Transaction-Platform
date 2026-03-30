package com.boot41.cardplatform.integration.redis.limits;

import com.boot41.cardplatform.service.limits.SpendingLimitPolicy;
import java.math.BigDecimal;
import java.util.UUID;

public interface SpendingLimitCounterStore {

    ReserveResult reserve(
            UUID userId,
            String currency,
            BigDecimal amount,
            SpendingLimitPolicy policy,
            String reservationId,
            long reservationTtlSeconds);

    void release(UUID userId, String reservationId);

    UsageSnapshot usage(UUID userId, String currency);

    record UsageSnapshot(BigDecimal dailySpent, BigDecimal monthlySpent) {
    }

    record ReserveResult(Status status, BigDecimal dailyUsed, BigDecimal monthlyUsed) {
    }

    enum Status {
        ALLOWED,
        ALREADY_RESERVED,
        PER_TRANSACTION_BREACH,
        DAILY_BREACH,
        MONTHLY_BREACH
    }
}
