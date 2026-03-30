package com.boot41.cardplatform.service.limits;

public enum SpendingLimitBreachType {
    NONE,
    PER_TRANSACTION,
    DAILY,
    MONTHLY,
    SERVICE_UNAVAILABLE
}
