package com.boot41.cardplatform.service.limits;

import java.math.BigDecimal;

public record SpendingLimitPolicy(
        String currency,
        BigDecimal perTransactionLimit,
        BigDecimal dailyLimit,
        BigDecimal monthlyLimit,
        boolean enabled) {
}
