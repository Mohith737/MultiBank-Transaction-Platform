package com.boot41.cardplatform.service.rewards;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.card.CardTier;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.rewards.RewardLedgerEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import com.boot41.cardplatform.integration.redis.rewards.RewardPointsStore;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.rewards.RewardLedgerRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.StripeObject;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RewardEarnServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private RewardLedgerRepository rewardLedgerRepository;

    @Mock
    private RewardRuleEvaluationService rewardRuleEvaluationService;

    @Mock
    private RewardPointsStore rewardPointsStore;

    @Mock
    private RewardsProperties rewardsProperties;

    @Mock
    private OutboxService outboxService;

    @Mock
    private Event event;

    @Mock
    private EventDataObjectDeserializer deserializer;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private RewardEarnService rewardEarnService;

    @Test
    void handlePaymentIntentSucceeded_parsesFromRawJsonWhenStripeDeserializerEmpty() {
        UUID txId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);

        CardEntity card = new CardEntity();
        card.setCardTier(CardTier.CLASSIC);

        TransactionEntity tx = new TransactionEntity();
        tx.setId(txId);
        tx.setUser(user);
        tx.setCard(card);
        tx.setMerchantMcc("5411");
        tx.setAmount(new BigDecimal("125.50"));
        tx.setStatus(TransactionStatus.AUTHORIZED);

        String rawDataObject = "{" +
                "\"id\":\"pi_test_123\"," +
                "\"object\":\"payment_intent\"," +
                "\"metadata\":{\"transaction_id\":\"" + txId + "\"}" +
                "}";

        when(event.getType()).thenReturn("payment_intent.succeeded");
        when(event.getId()).thenReturn("evt_test_1");
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);
        when(deserializer.getObject()).thenReturn(Optional.<StripeObject>empty());
        when(deserializer.getRawJson()).thenReturn(rawDataObject);

        when(transactionRepository.findById(txId)).thenReturn(Optional.of(tx));
        when(rewardLedgerRepository.existsByStripeEventId("evt_test_1")).thenReturn(false);
        when(rewardRuleEvaluationService.compute(eq(CardTier.CLASSIC), eq("5411"), any()))
                .thenReturn(new RewardRuleEvaluationService.RewardPointsComputation(null, 100));
        when(rewardLedgerRepository.sumPointsByUserId(userId)).thenReturn(0);
        when(rewardsProperties.getEarnMarkerTtlSeconds()).thenReturn(3600L);
        when(rewardPointsStore.earnIfAbsent(eq(userId), eq("evt_test_1"), eq(100), eq(3600L)))
                .thenReturn(new RewardPointsStore.EarnResult(true, 100));

        rewardEarnService.handlePaymentIntentSucceeded(event);

        verify(rewardLedgerRepository).save(any(RewardLedgerEntity.class));
        verify(outboxService).publish(eq("rewards.earned.v1"), eq(userId.toString()), any());
    }
}
