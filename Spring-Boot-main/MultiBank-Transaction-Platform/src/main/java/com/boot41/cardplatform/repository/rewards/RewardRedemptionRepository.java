package com.boot41.cardplatform.repository.rewards;

import com.boot41.cardplatform.entity.rewards.RewardRedemptionEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RewardRedemptionRepository extends JpaRepository<RewardRedemptionEntity, UUID> {
    Optional<RewardRedemptionEntity> findByUser_IdAndIdempotencyKey(UUID userId, String idempotencyKey);
}
