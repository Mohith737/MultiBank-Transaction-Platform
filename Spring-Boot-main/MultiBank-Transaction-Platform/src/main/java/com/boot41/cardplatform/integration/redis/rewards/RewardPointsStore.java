package com.boot41.cardplatform.integration.redis.rewards;

import java.util.UUID;

public interface RewardPointsStore {

    int currentBalance(UUID userId);

    int hydrateBalance(UUID userId, int balance);

    EarnResult earnIfAbsent(UUID userId, String stripeEventId, int points, long markerTtlSeconds);

    RedemptionResult redeem(UUID userId, String idempotencyKey, int points, long markerTtlSeconds);

    int rollbackRedemption(UUID userId, String idempotencyKey, int points, long markerTtlSeconds);

    record EarnResult(boolean applied, int balanceAfter) {
    }

    record RedemptionResult(Status status, int balanceAfter) {
    }

    enum Status {
        APPLIED,
        ALREADY_APPLIED,
        INSUFFICIENT
    }
}
