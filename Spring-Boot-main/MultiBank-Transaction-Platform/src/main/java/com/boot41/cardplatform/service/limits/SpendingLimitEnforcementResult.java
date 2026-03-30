package com.boot41.cardplatform.service.limits;

import java.math.BigDecimal;

public record SpendingLimitEnforcementResult(
        boolean allowed,
        SpendingLimitBreachType breachType,
        String reasonCode,
        boolean reservationCreated,
        BigDecimal dailyUsed,
        BigDecimal monthlyUsed,
        BigDecimal dailyLimit,
        BigDecimal monthlyLimit,
        boolean dailyNearThreshold,
        boolean monthlyNearThreshold) {
}
