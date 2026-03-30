package com.boot41.cardplatform.entity.transaction;

public enum TransactionStatus {
    INITIATED,
    FLAGGED_REVIEW,
    BLOCKED,
    LIMIT_BLOCKED,
    AUTHORIZATION_IN_PROGRESS,
    AUTHORIZED,
    AUTH_FAILED
}
