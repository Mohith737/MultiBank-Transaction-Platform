package com.boot41.cardplatform.service.limits;

import com.boot41.cardplatform.integration.redis.limits.SpendingLimitCounterStore;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class SpendingLimitEnforcementService {

    private final SpendingLimitService spendingLimitService;
    private final SpendingLimitCounterStore counterStore;
    private final SpendingLimitProperties spendingLimitProperties;

    public SpendingLimitEnforcementResult enforceBeforeAuthorization(
            UUID userId,
            BigDecimal amount,
            String currency,
            String idempotencyKey) {
        if (!spendingLimitProperties.isEnforcementEnabled()) {
            return allowed(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, false, false, false);
        }

        SpendingLimitPolicy policy = spendingLimitService.resolveEffectivePolicy(userId, currency);
        if (!policy.enabled()) {
            return allowed(
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    policy.dailyLimit(),
                    policy.monthlyLimit(),
                    false,
                    false,
                    false);
        }

        try {
            SpendingLimitCounterStore.ReserveResult reserveResult = counterStore.reserve(
                    userId,
                    policy.currency(),
                    amount,
                    policy,
                    idempotencyKey,
                    spendingLimitProperties.getReservationTtlSeconds());

            return switch (reserveResult.status()) {
                case ALLOWED -> allowed(
                        reserveResult.dailyUsed(),
                        reserveResult.monthlyUsed(),
                        policy.dailyLimit(),
                        policy.monthlyLimit(),
                        true,
                        isNearThreshold(reserveResult.dailyUsed(), policy.dailyLimit()),
                        isNearThreshold(reserveResult.monthlyUsed(), policy.monthlyLimit()));
                case ALREADY_RESERVED -> allowed(
                        reserveResult.dailyUsed(),
                        reserveResult.monthlyUsed(),
                        policy.dailyLimit(),
                        policy.monthlyLimit(),
                        true,
                        false,
                        false);
                case PER_TRANSACTION_BREACH -> denied(
                        SpendingLimitBreachType.PER_TRANSACTION,
                        "per_transaction_limit_exceeded",
                        reserveResult.dailyUsed(),
                        reserveResult.monthlyUsed(),
                        policy.dailyLimit(),
                        policy.monthlyLimit());
                case DAILY_BREACH -> denied(
                        SpendingLimitBreachType.DAILY,
                        "daily_limit_exceeded",
                        reserveResult.dailyUsed(),
                        reserveResult.monthlyUsed(),
                        policy.dailyLimit(),
                        policy.monthlyLimit());
                case MONTHLY_BREACH -> denied(
                        SpendingLimitBreachType.MONTHLY,
                        "monthly_limit_exceeded",
                        reserveResult.dailyUsed(),
                        reserveResult.monthlyUsed(),
                        policy.dailyLimit(),
                        policy.monthlyLimit());
            };
        } catch (RuntimeException ex) {
            log.error("Spending limit enforcement failed. userId={}, currency={}", userId, currency, ex);
            if (!spendingLimitProperties.isFailClosed()) {
                return allowed(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, false, false, false);
            }
            return denied(
                    SpendingLimitBreachType.SERVICE_UNAVAILABLE,
                    "limits_service_unavailable",
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO);
        }
    }

    public void releaseReservation(UUID userId, String idempotencyKey) {
        try {
            counterStore.release(userId, idempotencyKey);
        } catch (RuntimeException ex) {
            log.error("Failed to release spending limit reservation. userId={}, idempotencyKey={}", userId, idempotencyKey, ex);
            throw ex;
        }
    }

    public int nearThresholdPercent() {
        return spendingLimitProperties.getNearThresholdPercent();
    }

    private SpendingLimitEnforcementResult allowed(
            BigDecimal dailyUsed,
            BigDecimal monthlyUsed,
            BigDecimal dailyLimit,
            BigDecimal monthlyLimit,
            boolean reservationCreated,
            boolean dailyNearThreshold,
            boolean monthlyNearThreshold) {
        return new SpendingLimitEnforcementResult(
                true,
                SpendingLimitBreachType.NONE,
                null,
                reservationCreated,
                dailyUsed,
                monthlyUsed,
                dailyLimit,
                monthlyLimit,
                dailyNearThreshold,
                monthlyNearThreshold);
    }

    private SpendingLimitEnforcementResult denied(
            SpendingLimitBreachType breachType,
            String reasonCode,
            BigDecimal dailyUsed,
            BigDecimal monthlyUsed,
            BigDecimal dailyLimit,
            BigDecimal monthlyLimit) {
        return new SpendingLimitEnforcementResult(
                false,
                breachType,
                reasonCode,
                false,
                dailyUsed,
                monthlyUsed,
                dailyLimit,
                monthlyLimit,
                false,
                false);
    }

    private boolean isNearThreshold(BigDecimal used, BigDecimal limit) {
        if (limit == null || limit.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        BigDecimal percentage = used
                .multiply(BigDecimal.valueOf(100))
                .divide(limit, 2, RoundingMode.HALF_UP);
        return percentage.intValue() >= spendingLimitProperties.getNearThresholdPercent();
    }
}
