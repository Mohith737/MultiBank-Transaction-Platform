package com.boot41.cardplatform.service.limits;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

import com.boot41.cardplatform.dto.limits.UpsertSpendingLimitRequest;
import com.boot41.cardplatform.entity.limits.SpendingLimitEntity;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.redis.limits.SpendingLimitCounterStore;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.limits.SpendingLimitRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SpendingLimitServiceTest {

    @Mock
    private SpendingLimitRepository spendingLimitRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SpendingLimitCounterStore counterStore;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private OutboxService outboxService;

    @Spy
    private SpendingLimitValidator spendingLimitValidator;

    @Spy
    private SpendingLimitProperties spendingLimitProperties;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @InjectMocks
    private SpendingLimitService spendingLimitService;

    @BeforeEach
    void setUp() {
        spendingLimitProperties.setDefaultCurrency("USD");
        spendingLimitProperties.setDefaultPerTransaction(BigDecimal.valueOf(5000));
        spendingLimitProperties.setDefaultDaily(BigDecimal.valueOf(12000));
        spendingLimitProperties.setDefaultMonthly(BigDecimal.valueOf(100000));
    }

    @Test
    void upsertSpendingLimit_persistsAndPublishesEvent() {
        UUID userId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);

        UpsertSpendingLimitRequest request = new UpsertSpendingLimitRequest(
                "USD",
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(12000),
                BigDecimal.valueOf(100000),
                true);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(spendingLimitRepository.findByUser_IdAndCurrency(userId, "USD")).thenReturn(Optional.empty());
        when(spendingLimitRepository.save(any())).thenAnswer(invocation -> {
            SpendingLimitEntity entity = invocation.getArgument(0);
            entity.setId(UUID.randomUUID());
            entity.setUpdatedAt(OffsetDateTime.now());
            return entity;
        });
        when(counterStore.usage(userId, "USD"))
                .thenReturn(new SpendingLimitCounterStore.UsageSnapshot(BigDecimal.valueOf(120), BigDecimal.valueOf(2400)));

        var response = spendingLimitService.upsertSpendingLimit(userId, request, "idem-limit-upsert");

        assertEquals("USD", response.currency());
        assertEquals(BigDecimal.valueOf(5000), response.perTransactionLimit());
        assertEquals(BigDecimal.valueOf(120), response.usage().dailySpent());
        verify(outboxService).publish(eq("limits.config.updated.v1"), eq(userId.toString()), any());
        verify(idempotencyService).complete(any(), eq("idem-limit-upsert"), eq(200), any());
    }

    @Test
    void getSpendingLimit_whenNoStoredConfig_returnsDefaults() {
        UUID userId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(spendingLimitRepository.findByUser_IdAndCurrency(userId, "USD")).thenReturn(Optional.empty());
        when(counterStore.usage(userId, "USD"))
                .thenReturn(new SpendingLimitCounterStore.UsageSnapshot(BigDecimal.ZERO, BigDecimal.ZERO));

        var response = spendingLimitService.getSpendingLimit(userId, "USD");

        assertEquals("USD", response.currency());
        assertEquals(BigDecimal.valueOf(5000), response.perTransactionLimit());
        assertEquals(BigDecimal.valueOf(12000), response.dailyLimit());
        assertEquals(BigDecimal.valueOf(100000), response.monthlyLimit());
    }

    @Test
    void getSpendingLimit_withStoredNonDefaultCurrency_returnsConfiguredPolicy() {
        UUID userId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);

        SpendingLimitEntity inrPolicy = new SpendingLimitEntity();
        inrPolicy.setUser(user);
        inrPolicy.setCurrency("INR");
        inrPolicy.setPerTransactionLimit(BigDecimal.valueOf(8000));
        inrPolicy.setDailyLimit(BigDecimal.valueOf(20000));
        inrPolicy.setMonthlyLimit(BigDecimal.valueOf(100000));
        inrPolicy.setEnabled(true);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(spendingLimitRepository.findByUser_IdAndCurrency(userId, "INR")).thenReturn(Optional.of(inrPolicy));
        when(counterStore.usage(userId, "INR"))
                .thenReturn(new SpendingLimitCounterStore.UsageSnapshot(BigDecimal.valueOf(500), BigDecimal.valueOf(2000)));

        var response = spendingLimitService.getSpendingLimit(userId, "INR");

        assertEquals("INR", response.currency());
        assertEquals(BigDecimal.valueOf(8000), response.perTransactionLimit());
        assertEquals(BigDecimal.valueOf(500), response.usage().dailySpent());
    }

    @Test
    void getSpendingLimit_invalidCurrency_throwsBadRequestValidation() {
        UUID userId = UUID.randomUUID();
        UserEntity user = new UserEntity();
        user.setId(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThrows(IllegalArgumentException.class, () -> spendingLimitService.getSpendingLimit(userId, "US"));
        verify(spendingLimitRepository, never()).findByUser_IdAndCurrency(any(), any());
    }

    @Test
    void upsertSpendingLimit_invalidOrdering_throwsBadRequestValidation() {
        UUID userId = UUID.randomUUID();

        UpsertSpendingLimitRequest invalid = new UpsertSpendingLimitRequest(
                "USD",
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(1000),
                BigDecimal.valueOf(100000),
                true);

        assertThrows(IllegalArgumentException.class,
                () -> spendingLimitService.upsertSpendingLimit(userId, invalid, "idem-invalid"));

        verify(spendingLimitRepository, never()).save(any());
    }

    @Test
    void upsertSpendingLimit_whenUsageLookupFails_stillReturnsSuccess() {
        UUID userId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);

        UpsertSpendingLimitRequest request = new UpsertSpendingLimitRequest(
                "USD",
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(12000),
                BigDecimal.valueOf(100000),
                true);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(spendingLimitRepository.findByUser_IdAndCurrency(userId, "USD")).thenReturn(Optional.empty());
        when(spendingLimitRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new RuntimeException("redis down")).when(counterStore).usage(userId, "USD");

        var response = spendingLimitService.upsertSpendingLimit(userId, request, "idem-limit-upsert-redis-down");

        assertEquals(BigDecimal.ZERO, response.usage().dailySpent());
        assertEquals(BigDecimal.ZERO, response.usage().monthlySpent());
    }
}
