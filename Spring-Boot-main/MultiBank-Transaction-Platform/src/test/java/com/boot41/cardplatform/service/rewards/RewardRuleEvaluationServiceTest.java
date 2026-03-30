package com.boot41.cardplatform.service.rewards;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.entity.card.CardTier;
import com.boot41.cardplatform.entity.rewards.RewardRuleEntity;
import com.boot41.cardplatform.exception.BusinessRuleViolationException;
import com.boot41.cardplatform.repository.rewards.RewardRuleRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RewardRuleEvaluationServiceTest {

    @Mock
    private RewardRuleRepository rewardRuleRepository;

    @InjectMocks
    private RewardRuleEvaluationService rewardRuleEvaluationService;

    @Test
    void compute_prefersExactMccRule() {
        RewardRuleEntity exact = rule(CardTier.CLASSIC, "5411", new BigDecimal("2.0"), BigDecimal.ZERO, null, 10);
        when(rewardRuleRepository.findByActiveTrueAndCardTierAndMccOrderByPriorityAsc(CardTier.CLASSIC, "5411"))
                .thenReturn(List.of(exact));

        RewardRuleEvaluationService.RewardPointsComputation computation = rewardRuleEvaluationService
                .compute(CardTier.CLASSIC, "5411", new BigDecimal("100.00"));

        assertEquals(200, computation.points());
    }

    @Test
    void compute_fallsBackToTierDefaultRule() {
        RewardRuleEntity fallback = rule(CardTier.GOLD, "*", new BigDecimal("1.25"), BigDecimal.ZERO, null, 100);
        when(rewardRuleRepository.findByActiveTrueAndCardTierAndMccOrderByPriorityAsc(CardTier.GOLD, "5999"))
                .thenReturn(List.of());
        when(rewardRuleRepository.findByActiveTrueAndCardTierAndMccOrderByPriorityAsc(CardTier.GOLD, "*"))
                .thenReturn(List.of(fallback));

        RewardRuleEvaluationService.RewardPointsComputation computation = rewardRuleEvaluationService
                .compute(CardTier.GOLD, "5999", new BigDecimal("100.00"));

        assertEquals(125, computation.points());
    }

    @Test
    void compute_whenNoRule_throwsBusinessRuleViolation() {
        when(rewardRuleRepository.findByActiveTrueAndCardTierAndMccOrderByPriorityAsc(CardTier.PLATINUM, "6011"))
                .thenReturn(List.of());
        when(rewardRuleRepository.findByActiveTrueAndCardTierAndMccOrderByPriorityAsc(CardTier.PLATINUM, "*"))
                .thenReturn(List.of());

        assertThrows(
                BusinessRuleViolationException.class,
                () -> rewardRuleEvaluationService.compute(CardTier.PLATINUM, "6011", new BigDecimal("10.00")));
    }

    private RewardRuleEntity rule(
            CardTier tier,
            String mcc,
            BigDecimal pointsPerUnit,
            BigDecimal minAmount,
            Integer maxCap,
            int priority) {
        RewardRuleEntity entity = new RewardRuleEntity();
        entity.setCardTier(tier);
        entity.setMcc(mcc);
        entity.setPointsPerUnit(pointsPerUnit);
        entity.setMinAmount(minAmount);
        entity.setMaxCapPoints(maxCap);
        entity.setPriority(priority);
        entity.setActive(true);
        return entity;
    }
}
