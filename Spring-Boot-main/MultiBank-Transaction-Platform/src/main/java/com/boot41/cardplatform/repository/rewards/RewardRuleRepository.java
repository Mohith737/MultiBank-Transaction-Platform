package com.boot41.cardplatform.repository.rewards;

import com.boot41.cardplatform.entity.card.CardTier;
import com.boot41.cardplatform.entity.rewards.RewardRuleEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RewardRuleRepository extends JpaRepository<RewardRuleEntity, UUID> {
    List<RewardRuleEntity> findByActiveTrueAndCardTierAndMccOrderByPriorityAsc(CardTier cardTier, String mcc);
}
