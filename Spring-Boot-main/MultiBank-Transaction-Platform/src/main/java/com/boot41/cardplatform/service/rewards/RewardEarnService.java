package com.boot41.cardplatform.service.rewards;

import com.boot41.cardplatform.entity.rewards.RewardLedgerEntity;
import com.boot41.cardplatform.entity.rewards.RewardLedgerEntryType;
import com.boot41.cardplatform.entity.rewards.RewardReferenceType;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import com.boot41.cardplatform.event.rewards.RewardsEarnedEvent;
import com.boot41.cardplatform.integration.redis.rewards.RewardPointsStore;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.rewards.RewardLedgerRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.PaymentIntent;
import com.stripe.model.StripeObject;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class RewardEarnService {

    private final TransactionRepository transactionRepository;
    private final RewardLedgerRepository rewardLedgerRepository;
    private final RewardRuleEvaluationService rewardRuleEvaluationService;
    private final RewardPointsStore rewardPointsStore;
    private final RewardsProperties rewardsProperties;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    @Transactional
    public void handlePaymentIntentSucceeded(Event event) {
        if (!"payment_intent.succeeded".equals(event.getType())) {
            return;
        }

        ParsedPaymentIntent parsedPaymentIntent = parsePaymentIntent(event);

        Optional<TransactionEntity> transaction = resolveTransaction(parsedPaymentIntent);
        if (transaction.isEmpty()) {
            log.warn("Rewards earn ignored. paymentIntentId={} not linked to local transaction", parsedPaymentIntent.id());
            return;
        }

        TransactionEntity tx = transaction.get();
        if (tx.getStatus() != TransactionStatus.AUTHORIZED) {
            log.debug("Rewards earn skipped. transactionId={} status={}", tx.getId(), tx.getStatus());
            return;
        }

        if (rewardLedgerRepository.existsByStripeEventId(event.getId())) {
            return;
        }

        RewardRuleEvaluationService.RewardPointsComputation computation = rewardRuleEvaluationService.compute(
                tx.getCard().getCardTier(),
                tx.getMerchantMcc(),
                tx.getAmount());
        if (computation.points() <= 0) {
            return;
        }

        int currentBalance = defaultZero(rewardLedgerRepository.sumPointsByUserId(tx.getUser().getId()));
        int balanceAfter = currentBalance + computation.points();

        RewardLedgerEntity ledger = new RewardLedgerEntity();
        ledger.setUser(tx.getUser());
        ledger.setEntryType(RewardLedgerEntryType.EARN);
        ledger.setPointsDelta(computation.points());
        ledger.setBalanceAfter(balanceAfter);
        ledger.setReferenceType(RewardReferenceType.TRANSACTION);
        ledger.setReferenceId(tx.getId().toString());
        ledger.setStripeEventId(event.getId());
        ledger.setTransaction(tx);
        ledger.setDescription("Earned on transaction " + tx.getId());
        rewardLedgerRepository.save(ledger);

        syncEarnToRedis(tx.getUser().getId(), event.getId(), computation.points(), balanceAfter);

        outboxService.publish(
                "rewards.earned.v1",
                tx.getUser().getId().toString(),
                new RewardsEarnedEvent(
                        tx.getUser().getId(),
                        tx.getId(),
                        event.getId(),
                        computation.points(),
                        balanceAfter,
                        OffsetDateTime.now(ZoneOffset.UTC)));
    }

    private ParsedPaymentIntent parsePaymentIntent(Event event) {
        EventDataObjectDeserializer deserializer = event.getDataObjectDeserializer();
        Optional<StripeObject> stripeObject = deserializer.getObject();

        if (stripeObject.isPresent() && stripeObject.get() instanceof PaymentIntent paymentIntent) {
            String transactionId = null;
            Map<String, String> metadata = paymentIntent.getMetadata();
            if (metadata != null) {
                transactionId = metadata.get("transaction_id");
            }
            return new ParsedPaymentIntent(paymentIntent.getId(), transactionId);
        }

        return parsePaymentIntentFromRawJson(deserializer.getRawJson());
    }

    private ParsedPaymentIntent parsePaymentIntentFromRawJson(String rawJson) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode idNode = root.get("id");
            if (idNode == null || idNode.asText().isBlank()) {
                throw new IllegalArgumentException("Invalid Stripe payment_intent webhook payload");
            }

            JsonNode metadataNode = root.path("metadata");
            String transactionId = null;
            if (metadataNode.isObject()) {
                JsonNode transactionIdNode = metadataNode.get("transaction_id");
                if (transactionIdNode != null && !transactionIdNode.asText().isBlank()) {
                    transactionId = transactionIdNode.asText();
                }
            }
            return new ParsedPaymentIntent(idNode.asText(), transactionId);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid Stripe payment_intent webhook payload", ex);
        }
    }

    private Optional<TransactionEntity> resolveTransaction(ParsedPaymentIntent paymentIntent) {
        if (paymentIntent.transactionId() != null && !paymentIntent.transactionId().isBlank()) {
            try {
                return transactionRepository.findById(UUID.fromString(paymentIntent.transactionId()));
            } catch (IllegalArgumentException ignored) {
                log.warn("Invalid transaction_id metadata on payment intent. paymentIntentId={} transaction_id={}",
                        paymentIntent.id(), paymentIntent.transactionId());
            }
        }
        return transactionRepository.findByStripePaymentIntentId(paymentIntent.id());
    }

    private void syncEarnToRedis(UUID userId, String stripeEventId, int points, int fallbackBalanceAfter) {
        try {
            RewardPointsStore.EarnResult result = rewardPointsStore.earnIfAbsent(
                    userId,
                    stripeEventId,
                    points,
                    rewardsProperties.getEarnMarkerTtlSeconds());
            if (!result.applied()) {
                rewardPointsStore.hydrateBalance(userId, fallbackBalanceAfter);
            }
        } catch (RuntimeException ex) {
            if (rewardsProperties.isFailClosed()) {
                throw ex;
            }
            log.error("Failed to sync reward earn to Redis. userId={} stripeEventId={}", userId, stripeEventId, ex);
        }
    }

    private int defaultZero(Integer value) {
        return value == null ? 0 : value;
    }

    private record ParsedPaymentIntent(String id, String transactionId) {
    }
}
