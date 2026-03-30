package com.boot41.cardplatform.service.rewards;

import com.boot41.cardplatform.entity.card.CardTier;
import com.boot41.cardplatform.entity.rewards.RewardRuleEntity;
import com.boot41.cardplatform.exception.BusinessRuleViolationException;
import com.boot41.cardplatform.repository.rewards.RewardRuleRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RewardRuleEvaluationService {

    private static final String WILDCARD_MCC = "*";

    private final RewardRuleRepository rewardRuleRepository;

    public RewardPointsComputation compute(CardTier tier, String mcc, BigDecimal amount) {
        RewardRuleEntity rule = resolveRule(tier, mcc);
        if (amount.compareTo(rule.getMinAmount()) < 0) {
            return new RewardPointsComputation(rule, 0);
        }

        int points = amount.multiply(rule.getPointsPerUnit())
                .setScale(0, RoundingMode.DOWN)
                .intValue();

        if (rule.getMaxCapPoints() != null) {
            points = Math.min(points, rule.getMaxCapPoints());
        }

        return new RewardPointsComputation(rule, Math.max(points, 0));
    }

    private RewardRuleEntity resolveRule(CardTier tier, String mcc) {
        List<RewardRuleEntity> exactRules = rewardRuleRepository
                .findByActiveTrueAndCardTierAndMccOrderByPriorityAsc(tier, mcc);
        if (!exactRules.isEmpty()) {
            return exactRules.get(0);
        }

        List<RewardRuleEntity> tierDefault = rewardRuleRepository
                .findByActiveTrueAndCardTierAndMccOrderByPriorityAsc(tier, WILDCARD_MCC);
        if (!tierDefault.isEmpty()) {
            return tierDefault.get(0);
        }

        throw new BusinessRuleViolationException("No active reward rule found for card tier");
    }

    public record RewardPointsComputation(RewardRuleEntity rule, int points) {
    }
}
