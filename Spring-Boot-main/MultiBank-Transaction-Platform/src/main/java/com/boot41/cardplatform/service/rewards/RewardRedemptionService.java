package com.boot41.cardplatform.service.rewards;

import com.boot41.cardplatform.dto.rewards.RedeemRewardsRequest;
import com.boot41.cardplatform.dto.rewards.RedeemRewardsResponse;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.rewards.RewardLedgerEntity;
import com.boot41.cardplatform.entity.rewards.RewardLedgerEntryType;
import com.boot41.cardplatform.entity.rewards.RewardRedemptionEntity;
import com.boot41.cardplatform.entity.rewards.RewardRedemptionStatus;
import com.boot41.cardplatform.entity.rewards.RewardReferenceType;
import com.boot41.cardplatform.event.rewards.RewardsRedemptionCompletedEvent;
import com.boot41.cardplatform.event.rewards.RewardsRedemptionFailedEvent;
import com.boot41.cardplatform.event.rewards.RewardsRedemptionRequestedEvent;
import com.boot41.cardplatform.exception.IdempotencyConflictException;
import com.boot41.cardplatform.exception.InsufficientRewardPointsException;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.idempotency.IdempotencyReplay;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.redis.rewards.RewardPointsStore;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.rewards.RewardLedgerRepository;
import com.boot41.cardplatform.repository.rewards.RewardRedemptionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class RewardRedemptionService {

    private static final String IDEMPOTENCY_SCOPE_PREFIX = "REWARD_REDEEM";

    private final UserRepository userRepository;
    private final RewardLedgerRepository rewardLedgerRepository;
    private final RewardRedemptionRepository rewardRedemptionRepository;
    private final RewardPointsStore rewardPointsStore;
    private final RewardsProperties rewardsProperties;
    private final IdempotencyService idempotencyService;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    @Transactional
    public RedeemRewardsResponse redeem(UUID userId, RedeemRewardsRequest request, String idempotencyKey) {
        String scope = IDEMPOTENCY_SCOPE_PREFIX + ":" + userId;
        String payload = toJson(request);

        Optional<IdempotencyReplay> replay = idempotencyService.begin(scope, idempotencyKey, payload);
        if (replay.isPresent()) {
            return fromJson(replay.get().responseBody(), RedeemRewardsResponse.class);
        }

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Optional<RewardRedemptionEntity> existingRedemption = rewardRedemptionRepository
                .findByUser_IdAndIdempotencyKey(userId, idempotencyKey);
        if (existingRedemption.isPresent()) {
            return resolveExistingRedemption(scope, idempotencyKey, userId, existingRedemption.get());
        }

        RewardRedemptionEntity redemption = new RewardRedemptionEntity();
        redemption.setUser(user);
        redemption.setCheckoutReference(request.checkoutReference());
        redemption.setPointsRequested(request.points());
        redemption.setPointsApplied(0);
        redemption.setStatus(RewardRedemptionStatus.REQUESTED);
        redemption.setIdempotencyKey(idempotencyKey);
        try {
            redemption = rewardRedemptionRepository.save(redemption);
        } catch (DataIntegrityViolationException ex) {
            RewardRedemptionEntity existingAfterConflict = rewardRedemptionRepository
                    .findByUser_IdAndIdempotencyKey(userId, idempotencyKey)
                    .orElseThrow(() -> new IdempotencyConflictException("Idempotency conflict while creating redemption"));
            return resolveExistingRedemption(scope, idempotencyKey, userId, existingAfterConflict);
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        outboxService.publish(
                "rewards.redemption.requested.v1",
                redemption.getId().toString(),
                new RewardsRedemptionRequestedEvent(
                        redemption.getId(),
                        userId,
                        request.points(),
                        request.checkoutReference(),
                        now));

        RewardPointsStore.RedemptionResult redisResult = rewardPointsStore.redeem(
                userId,
                idempotencyKey,
                request.points(),
                rewardsProperties.getRedemptionMarkerTtlSeconds());

        if (redisResult.status() == RewardPointsStore.Status.INSUFFICIENT) {
            redemption.setStatus(RewardRedemptionStatus.FAILED);
            redemption.setFailureReason("insufficient_reward_points");
            rewardRedemptionRepository.save(redemption);
            outboxService.publish(
                    "rewards.redemption.failed.v1",
                    redemption.getId().toString(),
                    new RewardsRedemptionFailedEvent(
                            redemption.getId(),
                            userId,
                            request.points(),
                            "insufficient_reward_points",
                            OffsetDateTime.now(ZoneOffset.UTC)));
            throw new InsufficientRewardPointsException("Available points are lower than requested redemption points");
        }

        try {
            RewardLedgerEntity ledger = new RewardLedgerEntity();
            ledger.setUser(user);
            ledger.setEntryType(RewardLedgerEntryType.REDEEM);
            ledger.setPointsDelta(-request.points());
            ledger.setBalanceAfter(redisResult.balanceAfter());
            ledger.setReferenceType(RewardReferenceType.REDEMPTION);
            ledger.setReferenceId(redemption.getId().toString());
            ledger.setDescription(request.description());
            rewardLedgerRepository.save(ledger);

            redemption.setStatus(RewardRedemptionStatus.COMPLETED);
            redemption.setPointsApplied(request.points());
            redemption.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
            rewardRedemptionRepository.save(redemption);

            outboxService.publish(
                    "rewards.redemption.completed.v1",
                    redemption.getId().toString(),
                    new RewardsRedemptionCompletedEvent(
                            redemption.getId(),
                            userId,
                            request.points(),
                            redisResult.balanceAfter(),
                            OffsetDateTime.now(ZoneOffset.UTC)));

            RedeemRewardsResponse response = toResponse(redemption, redisResult.balanceAfter());
            idempotencyService.complete(scope, idempotencyKey, HttpStatus.ACCEPTED.value(), toJson(response));
            return response;
        } catch (RuntimeException ex) {
            rollbackRedis(userId, idempotencyKey, request.points());
            throw ex;
        }
    }

    private RedeemRewardsResponse resolveExistingRedemption(
            String scope,
            String idempotencyKey,
            UUID userId,
            RewardRedemptionEntity redemption) {
        return switch (redemption.getStatus()) {
            case COMPLETED -> {
                RedeemRewardsResponse replayResponse = toResponse(redemption, rewardPointsStore.currentBalance(userId));
                idempotencyService.complete(scope, idempotencyKey, HttpStatus.ACCEPTED.value(), toJson(replayResponse));
                yield replayResponse;
            }
            case FAILED -> {
                if ("insufficient_reward_points".equals(redemption.getFailureReason())) {
                    throw new InsufficientRewardPointsException("Available points are lower than requested redemption points");
                }
                throw new IdempotencyConflictException("Redemption request previously failed for this idempotency key");
            }
            case REQUESTED -> throw new IdempotencyConflictException("Redemption is already being processed for this idempotency key");
            case REVERSED -> throw new IdempotencyConflictException("Redemption has already been reversed for this idempotency key");
        };
    }

    private RedeemRewardsResponse toResponse(RewardRedemptionEntity redemption, int remainingBalance) {
        OffsetDateTime processedAt = redemption.getCompletedAt() == null
                ? OffsetDateTime.now(ZoneOffset.UTC)
                : redemption.getCompletedAt();
        return new RedeemRewardsResponse(
                redemption.getId(),
                redemption.getStatus().name(),
                redemption.getPointsApplied(),
                remainingBalance,
                processedAt);
    }

    private void rollbackRedis(UUID userId, String idempotencyKey, int points) {
        try {
            rewardPointsStore.rollbackRedemption(
                    userId,
                    idempotencyKey,
                    points,
                    rewardsProperties.getRedemptionMarkerTtlSeconds());
        } catch (RuntimeException rollbackEx) {
            log.error(
                    "Failed to rollback reward redemption Redis state. userId={} idempotencyKey={}",
                    userId,
                    idempotencyKey,
                    rollbackEx);
        }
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
