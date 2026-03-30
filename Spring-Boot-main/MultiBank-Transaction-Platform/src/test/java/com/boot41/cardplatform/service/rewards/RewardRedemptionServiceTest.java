package com.boot41.cardplatform.service.rewards;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.dto.rewards.RedeemRewardsRequest;
import com.boot41.cardplatform.dto.rewards.RedeemRewardsResponse;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.rewards.RewardRedemptionEntity;
import com.boot41.cardplatform.entity.rewards.RewardRedemptionStatus;
import com.boot41.cardplatform.exception.IdempotencyConflictException;
import com.boot41.cardplatform.exception.InsufficientRewardPointsException;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.redis.rewards.RewardPointsStore;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.rewards.RewardLedgerRepository;
import com.boot41.cardplatform.repository.rewards.RewardRedemptionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class RewardRedemptionServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RewardLedgerRepository rewardLedgerRepository;

    @Mock
    private RewardRedemptionRepository rewardRedemptionRepository;

    @Mock
    private RewardPointsStore rewardPointsStore;

    @Mock
    private RewardsProperties rewardsProperties;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private OutboxService outboxService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @InjectMocks
    private RewardRedemptionService rewardRedemptionService;

    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
    }

    @Test
    void redeem_whenInsufficientBalance_throwsConflictException() {
        RedeemRewardsRequest request = new RedeemRewardsRequest(200, "order-1", "Apply");
        UserEntity user = new UserEntity();
        user.setId(userId);

        RewardRedemptionEntity saved = new RewardRedemptionEntity();
        saved.setId(UUID.randomUUID());
        saved.setUser(user);
        saved.setIdempotencyKey("idem-1");

        when(idempotencyService.begin(anyString(), eq("idem-1"), anyString())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(rewardRedemptionRepository.findByUser_IdAndIdempotencyKey(userId, "idem-1")).thenReturn(Optional.empty());
        when(rewardRedemptionRepository.save(any(RewardRedemptionEntity.class))).thenReturn(saved);
        when(rewardsProperties.getRedemptionMarkerTtlSeconds()).thenReturn(1800L);
        when(rewardPointsStore.redeem(eq(userId), eq("idem-1"), eq(200), anyLong()))
                .thenReturn(new RewardPointsStore.RedemptionResult(RewardPointsStore.Status.INSUFFICIENT, 10));

        assertThrows(
                InsufficientRewardPointsException.class,
                () -> rewardRedemptionService.redeem(userId, request, "idem-1"));

        verify(outboxService).publish(eq("rewards.redemption.failed.v1"), anyString(), any());
    }

    @Test
    void redeem_whenExistingCompleted_returnsReplayWithoutNewInsert() {
        RedeemRewardsRequest request = new RedeemRewardsRequest(200, "order-1", "Apply");
        UserEntity user = new UserEntity();
        user.setId(userId);

        RewardRedemptionEntity completed = new RewardRedemptionEntity();
        completed.setId(UUID.randomUUID());
        completed.setUser(user);
        completed.setStatus(RewardRedemptionStatus.COMPLETED);
        completed.setPointsApplied(200);
        completed.setCompletedAt(OffsetDateTime.now());

        when(idempotencyService.begin(anyString(), eq("idem-completed"), anyString())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(rewardRedemptionRepository.findByUser_IdAndIdempotencyKey(userId, "idem-completed"))
                .thenReturn(Optional.of(completed));
        when(rewardPointsStore.currentBalance(userId)).thenReturn(650);

        RedeemRewardsResponse response = rewardRedemptionService.redeem(userId, request, "idem-completed");

        assertNotNull(response);
        assertEquals("COMPLETED", response.status());
        assertEquals(200, response.pointsDebited());
        assertEquals(650, response.remainingPoints());
        verify(idempotencyService).complete(anyString(), eq("idem-completed"), eq(HttpStatus.ACCEPTED.value()), anyString());
        verify(rewardRedemptionRepository, never()).save(any(RewardRedemptionEntity.class));
        verify(rewardPointsStore, never()).redeem(eq(userId), eq("idem-completed"), anyInt(), anyLong());
        verify(outboxService, never()).publish(eq("rewards.redemption.requested.v1"), anyString(), any());
    }

    @Test
    void redeem_whenExistingFailedInsufficient_throwsInsufficientWithoutInsert() {
        RedeemRewardsRequest request = new RedeemRewardsRequest(200, "order-1", "Apply");
        UserEntity user = new UserEntity();
        user.setId(userId);

        RewardRedemptionEntity failed = new RewardRedemptionEntity();
        failed.setId(UUID.randomUUID());
        failed.setUser(user);
        failed.setStatus(RewardRedemptionStatus.FAILED);
        failed.setFailureReason("insufficient_reward_points");

        when(idempotencyService.begin(anyString(), eq("idem-failed"), anyString())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(rewardRedemptionRepository.findByUser_IdAndIdempotencyKey(userId, "idem-failed"))
                .thenReturn(Optional.of(failed));

        assertThrows(
                InsufficientRewardPointsException.class,
                () -> rewardRedemptionService.redeem(userId, request, "idem-failed"));

        verify(rewardRedemptionRepository, never()).save(any(RewardRedemptionEntity.class));
        verify(rewardPointsStore, never()).redeem(eq(userId), eq("idem-failed"), anyInt(), anyLong());
        verify(outboxService, never()).publish(eq("rewards.redemption.requested.v1"), anyString(), any());
    }

    @Test
    void redeem_whenExistingRequested_throwsIdempotencyConflict() {
        RedeemRewardsRequest request = new RedeemRewardsRequest(200, "order-1", "Apply");
        UserEntity user = new UserEntity();
        user.setId(userId);

        RewardRedemptionEntity requested = new RewardRedemptionEntity();
        requested.setId(UUID.randomUUID());
        requested.setUser(user);
        requested.setStatus(RewardRedemptionStatus.REQUESTED);

        when(idempotencyService.begin(anyString(), eq("idem-requested"), anyString())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(rewardRedemptionRepository.findByUser_IdAndIdempotencyKey(userId, "idem-requested"))
                .thenReturn(Optional.of(requested));

        assertThrows(
                IdempotencyConflictException.class,
                () -> rewardRedemptionService.redeem(userId, request, "idem-requested"));

        verify(rewardRedemptionRepository, never()).save(any(RewardRedemptionEntity.class));
        verify(rewardPointsStore, never()).redeem(eq(userId), eq("idem-requested"), anyInt(), anyLong());
    }

    @Test
    void redeem_whenInsertHitsDuplicateKey_reloadsExistingAndReturnsReplay() {
        RedeemRewardsRequest request = new RedeemRewardsRequest(200, "order-1", "Apply");
        UserEntity user = new UserEntity();
        user.setId(userId);

        RewardRedemptionEntity completed = new RewardRedemptionEntity();
        completed.setId(UUID.randomUUID());
        completed.setUser(user);
        completed.setStatus(RewardRedemptionStatus.COMPLETED);
        completed.setPointsApplied(200);
        completed.setCompletedAt(OffsetDateTime.now());

        when(idempotencyService.begin(anyString(), eq("idem-dup"), anyString())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(rewardRedemptionRepository.findByUser_IdAndIdempotencyKey(userId, "idem-dup"))
                .thenReturn(Optional.empty(), Optional.of(completed));
        when(rewardRedemptionRepository.save(any(RewardRedemptionEntity.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));
        when(rewardPointsStore.currentBalance(userId)).thenReturn(450);

        RedeemRewardsResponse response = rewardRedemptionService.redeem(userId, request, "idem-dup");

        assertEquals("COMPLETED", response.status());
        assertEquals(450, response.remainingPoints());
        verify(idempotencyService).complete(anyString(), eq("idem-dup"), eq(HttpStatus.ACCEPTED.value()), anyString());
        verify(rewardPointsStore, never()).redeem(eq(userId), eq("idem-dup"), anyInt(), anyLong());
    }
}
