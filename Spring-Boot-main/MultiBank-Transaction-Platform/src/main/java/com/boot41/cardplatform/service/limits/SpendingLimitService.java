package com.boot41.cardplatform.service.limits;

import com.boot41.cardplatform.dto.limits.SpendingLimitResponse;
import com.boot41.cardplatform.dto.limits.UpsertSpendingLimitRequest;
import com.boot41.cardplatform.entity.limits.SpendingLimitEntity;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.event.limits.LimitsConfigUpdatedEvent;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.idempotency.IdempotencyReplay;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.redis.limits.SpendingLimitCounterStore;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.limits.SpendingLimitRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SpendingLimitService {

    private static final String IDEMPOTENCY_SCOPE_PREFIX = "SPENDING_LIMIT_UPSERT";

    private final SpendingLimitRepository spendingLimitRepository;
    private final UserRepository userRepository;
    private final SpendingLimitValidator spendingLimitValidator;
    private final SpendingLimitProperties spendingLimitProperties;
    private final SpendingLimitCounterStore counterStore;
    private final IdempotencyService idempotencyService;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    @Transactional
    public SpendingLimitResponse upsertSpendingLimit(UUID userId, UpsertSpendingLimitRequest request, String idempotencyKey) {
        spendingLimitValidator.validate(request);
        String currency = spendingLimitValidator.normalizeCurrency(request.currency());

        String scope = IDEMPOTENCY_SCOPE_PREFIX + ":" + userId;
        Optional<IdempotencyReplay> replay = idempotencyService.begin(scope, idempotencyKey, toJson(request));
        if (replay.isPresent()) {
            return fromJson(replay.get().responseBody(), SpendingLimitResponse.class);
        }

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        SpendingLimitEntity entity = spendingLimitRepository.findByUser_IdAndCurrency(userId, currency)
                .orElseGet(() -> {
                    SpendingLimitEntity created = new SpendingLimitEntity();
                    created.setUser(user);
                    created.setCurrency(currency);
                    return created;
                });

        entity.setPerTransactionLimit(request.perTransactionLimit());
        entity.setDailyLimit(request.dailyLimit());
        entity.setMonthlyLimit(request.monthlyLimit());
        entity.setEnabled(request.enabled() == null || request.enabled());

        SpendingLimitEntity saved = spendingLimitRepository.save(entity);
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC);

        outboxService.publish(
                "limits.config.updated.v1",
                userId.toString(),
                new LimitsConfigUpdatedEvent(
                        userId,
                        saved.getCurrency(),
                        saved.getPerTransactionLimit(),
                        saved.getDailyLimit(),
                        saved.getMonthlyLimit(),
                        saved.isEnabled(),
                        occurredAt));

        SpendingLimitResponse response = mapResponse(userId, saved, safeUsage(userId, currency));
        idempotencyService.complete(scope, idempotencyKey, HttpStatus.OK.value(), toJson(response));
        return response;
    }

    @Transactional(readOnly = true)
    public SpendingLimitResponse getSpendingLimit(UUID userId, String currency) {
        userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String normalizedCurrency = spendingLimitValidator.normalizeCurrency(currency);
        Optional<SpendingLimitEntity> existing = spendingLimitRepository.findByUser_IdAndCurrency(userId, normalizedCurrency);

        SpendingLimitPolicy policy;
        OffsetDateTime updatedAt;
        if (existing.isPresent()) {
            SpendingLimitEntity entity = existing.get();
            policy = new SpendingLimitPolicy(
                    entity.getCurrency(),
                    entity.getPerTransactionLimit(),
                    entity.getDailyLimit(),
                    entity.getMonthlyLimit(),
                    entity.isEnabled());
            updatedAt = entity.getUpdatedAt() == null ? entity.getCreatedAt() : entity.getUpdatedAt();
        } else {
            policy = defaultPolicy(normalizedCurrency);
            updatedAt = null;
        }

        SpendingLimitCounterStore.UsageSnapshot usage = safeUsage(userId, policy.currency());
        return new SpendingLimitResponse(
                userId,
                policy.currency(),
                policy.perTransactionLimit(),
                policy.dailyLimit(),
                policy.monthlyLimit(),
                policy.enabled(),
                updatedAt,
                new SpendingLimitResponse.Usage(usage.dailySpent(), usage.monthlySpent()));
    }

    @Transactional(readOnly = true)
    public SpendingLimitPolicy resolveEffectivePolicy(UUID userId, String currency) {
        String normalizedCurrency = spendingLimitValidator.normalizeCurrency(currency);
        return spendingLimitRepository.findByUser_IdAndCurrency(userId, normalizedCurrency)
                .map(entity -> new SpendingLimitPolicy(
                        entity.getCurrency(),
                        entity.getPerTransactionLimit(),
                        entity.getDailyLimit(),
                        entity.getMonthlyLimit(),
                        entity.isEnabled()))
                .orElseGet(() -> defaultPolicy(normalizedCurrency));
    }

    private SpendingLimitPolicy defaultPolicy(String currency) {
        return new SpendingLimitPolicy(
                currency,
                normalizeMoney(spendingLimitProperties.getDefaultPerTransaction()),
                normalizeMoney(spendingLimitProperties.getDefaultDaily()),
                normalizeMoney(spendingLimitProperties.getDefaultMonthly()),
                true);
    }

    private SpendingLimitResponse mapResponse(
            UUID userId,
            SpendingLimitEntity entity,
            SpendingLimitCounterStore.UsageSnapshot usage) {
        OffsetDateTime updatedAt = entity.getUpdatedAt() == null ? entity.getCreatedAt() : entity.getUpdatedAt();
        return new SpendingLimitResponse(
                userId,
                entity.getCurrency(),
                entity.getPerTransactionLimit(),
                entity.getDailyLimit(),
                entity.getMonthlyLimit(),
                entity.isEnabled(),
                updatedAt,
                new SpendingLimitResponse.Usage(usage.dailySpent(), usage.monthlySpent()));
    }

    private SpendingLimitCounterStore.UsageSnapshot safeUsage(UUID userId, String currency) {
        try {
            return counterStore.usage(userId, currency);
        } catch (RuntimeException ex) {
            log.warn("Failed to read limit usage from Redis. userId={}, currency={}", userId, currency, ex);
            return new SpendingLimitCounterStore.UsageSnapshot(BigDecimal.ZERO, BigDecimal.ZERO);
        }
    }

    private BigDecimal normalizeMoney(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JSON", ex);
        }
    }

    private <T> T fromJson(String value, Class<T> type) {
        try {
            return objectMapper.readValue(value, type);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to deserialize JSON", ex);
        }
    }
}
