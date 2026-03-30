package com.boot41.cardplatform.service.limits;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.integration.redis.limits.SpendingLimitCounterStore;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SpendingLimitEnforcementServiceTest {

    @Mock
    private SpendingLimitService spendingLimitService;

    @Mock
    private SpendingLimitCounterStore counterStore;

    @Spy
    private SpendingLimitProperties spendingLimitProperties;

    @InjectMocks
    private SpendingLimitEnforcementService spendingLimitEnforcementService;

    @BeforeEach
    void setUp() {
        spendingLimitProperties.setEnforcementEnabled(true);
        spendingLimitProperties.setFailClosed(true);
        spendingLimitProperties.setNearThresholdPercent(80);
        spendingLimitProperties.setReservationTtlSeconds(1800);
    }

    @Test
    void enforceBeforeAuthorization_allow_returnsAllowedResult() {
        UUID userId = UUID.randomUUID();
        SpendingLimitPolicy policy = new SpendingLimitPolicy(
                "USD",
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(12000),
                BigDecimal.valueOf(100000),
                true);

        when(spendingLimitService.resolveEffectivePolicy(userId, "USD")).thenReturn(policy);
        when(counterStore.reserve(userId, "USD", BigDecimal.valueOf(100), policy, "idem-1", 1800))
                .thenReturn(new SpendingLimitCounterStore.ReserveResult(
                        SpendingLimitCounterStore.Status.ALLOWED,
                        BigDecimal.valueOf(100),
                        BigDecimal.valueOf(500)));

        SpendingLimitEnforcementResult result = spendingLimitEnforcementService
                .enforceBeforeAuthorization(userId, BigDecimal.valueOf(100), "USD", "idem-1");

        assertTrue(result.allowed());
        assertEquals(SpendingLimitBreachType.NONE, result.breachType());
        assertTrue(result.reservationCreated());
    }

    @Test
    void enforceBeforeAuthorization_dailyBreach_returnsDeniedResult() {
        UUID userId = UUID.randomUUID();
        SpendingLimitPolicy policy = new SpendingLimitPolicy(
                "USD",
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(12000),
                BigDecimal.valueOf(100000),
                true);

        when(spendingLimitService.resolveEffectivePolicy(userId, "USD")).thenReturn(policy);
        when(counterStore.reserve(userId, "USD", BigDecimal.valueOf(2000), policy, "idem-2", 1800))
                .thenReturn(new SpendingLimitCounterStore.ReserveResult(
                        SpendingLimitCounterStore.Status.DAILY_BREACH,
                        BigDecimal.valueOf(11900),
                        BigDecimal.valueOf(10000)));

        SpendingLimitEnforcementResult result = spendingLimitEnforcementService
                .enforceBeforeAuthorization(userId, BigDecimal.valueOf(2000), "USD", "idem-2");

        assertFalse(result.allowed());
        assertEquals(SpendingLimitBreachType.DAILY, result.breachType());
        assertEquals("daily_limit_exceeded", result.reasonCode());
    }

    @Test
    void enforceBeforeAuthorization_redisFailure_failClosedReturnsDenied() {
        UUID userId = UUID.randomUUID();
        SpendingLimitPolicy policy = new SpendingLimitPolicy(
                "USD",
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(12000),
                BigDecimal.valueOf(100000),
                true);

        when(spendingLimitService.resolveEffectivePolicy(userId, "USD")).thenReturn(policy);
        doThrow(new RuntimeException("redis unavailable")).when(counterStore)
                .reserve(userId, "USD", BigDecimal.valueOf(100), policy, "idem-3", 1800);

        SpendingLimitEnforcementResult result = spendingLimitEnforcementService
                .enforceBeforeAuthorization(userId, BigDecimal.valueOf(100), "USD", "idem-3");

        assertFalse(result.allowed());
        assertEquals(SpendingLimitBreachType.SERVICE_UNAVAILABLE, result.breachType());
        assertEquals("limits_service_unavailable", result.reasonCode());
    }

    @Test
    void releaseReservation_delegatesToStore() {
        UUID userId = UUID.randomUUID();
        spendingLimitEnforcementService.releaseReservation(userId, "idem-4");
        verify(counterStore).release(userId, "idem-4");
    }
}
