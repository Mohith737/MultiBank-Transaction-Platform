package com.boot41.cardplatform.service.transaction;

import com.boot41.cardplatform.dto.transaction.InitiateTransactionRequest;
import com.boot41.cardplatform.dto.transaction.InitiateTransactionResponse;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.card.CardStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.entity.transaction.FraudDecision;
import com.boot41.cardplatform.entity.transaction.TransactionAttemptEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import com.boot41.cardplatform.event.limits.TransactionLimitBreachedEvent;
import com.boot41.cardplatform.event.limits.TransactionLimitThresholdNearEvent;
import com.boot41.cardplatform.event.transaction.TransactionAuthorizationFailedEvent;
import com.boot41.cardplatform.event.transaction.TransactionAuthorizationRequestedEvent;
import com.boot41.cardplatform.event.transaction.TransactionAuthorizedEvent;
import com.boot41.cardplatform.event.transaction.TransactionFraudBlockedEvent;
import com.boot41.cardplatform.event.transaction.TransactionFraudFlaggedEvent;
import com.boot41.cardplatform.event.transaction.TransactionInitiatedEvent;
import com.boot41.cardplatform.event.transaction.TransactionRouteSelectedEvent;
import com.boot41.cardplatform.exception.ForbiddenOperationException;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.idempotency.IdempotencyReplay;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.stripe.transaction.StripePaymentIntentPort;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.transaction.TransactionAttemptRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import com.boot41.cardplatform.security.crypto.DataEncryptionService;
import com.boot41.cardplatform.service.fraud.FraudScreeningService;
import com.boot41.cardplatform.service.limits.SpendingLimitBreachType;
import com.boot41.cardplatform.service.limits.SpendingLimitEnforcementResult;
import com.boot41.cardplatform.service.limits.SpendingLimitEnforcementService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Slf4j
public class TransactionInitiationService {

    private static final String IDEMPOTENCY_SCOPE_PREFIX = "TRANSACTION_INITIATE";

    private final UserRepository userRepository;
    private final CardRepository cardRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionAttemptRepository transactionAttemptRepository;
    private final FraudScreeningService fraudScreeningService;
    private final BankRoutingService bankRoutingService;
    private final StripePaymentIntentPort stripePaymentIntentPort;
    private final DataEncryptionService dataEncryptionService;
    private final SpendingLimitEnforcementService spendingLimitEnforcementService;
    private final IdempotencyService idempotencyService;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public TransactionInitiationService(
            UserRepository userRepository,
            CardRepository cardRepository,
            TransactionRepository transactionRepository,
            TransactionAttemptRepository transactionAttemptRepository,
            FraudScreeningService fraudScreeningService,
            BankRoutingService bankRoutingService,
            StripePaymentIntentPort stripePaymentIntentPort,
            DataEncryptionService dataEncryptionService,
            SpendingLimitEnforcementService spendingLimitEnforcementService,
            IdempotencyService idempotencyService,
            OutboxService outboxService,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.cardRepository = cardRepository;
        this.transactionRepository = transactionRepository;
        this.transactionAttemptRepository = transactionAttemptRepository;
        this.fraudScreeningService = fraudScreeningService;
        this.bankRoutingService = bankRoutingService;
        this.stripePaymentIntentPort = stripePaymentIntentPort;
        this.dataEncryptionService = dataEncryptionService;
        this.spendingLimitEnforcementService = spendingLimitEnforcementService;
        this.idempotencyService = idempotencyService;
        this.outboxService = outboxService;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public TransactionInitiationResult initiateTransaction(UUID userId, InitiateTransactionRequest request, String idempotencyKey) {
        String scope = IDEMPOTENCY_SCOPE_PREFIX + ":" + userId;
        String requestPayload = toJson(request);
        Optional<IdempotencyReplay> replay = idempotencyService.begin(scope, idempotencyKey, requestPayload);
        if (replay.isPresent()) {
            return new TransactionInitiationResult(
                    HttpStatus.valueOf(replay.get().responseCode()),
                    fromJson(replay.get().responseBody(), InitiateTransactionResponse.class));
        }

        InitiateTransactionRequest.CaptureMethod captureMethod = request.captureMethod() == null
                ? InitiateTransactionRequest.CaptureMethod.AUTOMATIC
                : request.captureMethod();

        PrepareResult prepared = inTransaction(() -> prepareTransaction(userId, request, idempotencyKey));
        if (prepared.shortCircuitResult() != null) {
            idempotencyService.complete(
                    scope,
                    idempotencyKey,
                    prepared.shortCircuitResult().httpStatus().value(),
                    toJson(prepared.shortCircuitResult().response()));
            return prepared.shortCircuitResult();
        }

        StripePaymentIntentPort.StripePaymentIntentResult stripeResult;
        try {
            stripeResult = stripePaymentIntentPort.createAndConfirm(
                    prepared.stripeCustomerId(),
                    prepared.paymentMethodId(),
                    request.amount(),
                    request.currency(),
                    scopedStripeIdempotencyKey(userId, idempotencyKey),
                    captureMethod,
                    Map.of(
                            "transaction_id", prepared.transactionId().toString(),
                            "user_id", userId.toString(),
                            "bank_partner", prepared.bankPartnerCode()));
        } catch (RuntimeException ex) {
            if (prepared.limitReservationCreated()) {
                releaseLimitReservationSafely(userId, idempotencyKey);
            }
            inTransactionWithoutResult(() -> markAuthorizationFailedAfterStripeError(prepared.transactionId(), userId, ex));
            throw ex;
        }

        FinalizedAuthorization finalized = inTransaction(() -> persistAuthorizationResult(
                prepared.transaction(),
                stripeResult));
        if (!stripeResult.isAuthorized() && prepared.limitReservationCreated()) {
            releaseLimitReservationSafely(userId, idempotencyKey);
        }
        try {
            inTransactionWithoutResult(() -> persistPostAuthorizationSideEffects(
                    finalized.transaction(),
                    userId,
                    prepared.fraudResult(),
                    prepared.routingDecision(),
                    stripeResult));
        } catch (RuntimeException ex) {
            log.error(
                    "Post-authorization side effects failed; reconciliation required. correlationId={}, transactionId={}, paymentIntentId={}",
                    MDC.get("correlationId"),
                    finalized.transaction().getId(),
                    stripeResult.paymentIntentId(),
                    ex);
        }
        TransactionInitiationResult result = new TransactionInitiationResult(HttpStatus.CREATED, new InitiateTransactionResponse(
                finalized.transaction().getId(),
                finalized.transaction().getStatus().name(),
                prepared.fraudResult().decision().name(),
                new InitiateTransactionResponse.RoutingInfo(
                        prepared.routingDecision().bankPartner().getPartnerCode(),
                        prepared.routingDecision().reason()),
                stripeResult.paymentIntentId(),
                stripeResult.clientSecret(),
                finalized.transaction().getFailureReason()));
        idempotencyService.complete(scope, idempotencyKey, result.httpStatus().value(), toJson(result.response()));
        return result;
    }

    private PrepareResult prepareTransaction(UUID userId, InitiateTransactionRequest request, String idempotencyKey) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenOperationException("Account is not ACTIVE");
        }

        CardEntity card = cardRepository.findByIdAndUser_IdAndStatus(request.cardId(), userId, CardStatus.LINKED)
                .orElseThrow(() -> new ResourceNotFoundException("Active linked card not found for user"));
        if (user.getStripeCustomerId() == null || user.getStripeCustomerId().isBlank()) {
            throw new ResourceNotFoundException("Stripe customer not found for user");
        }

        TransactionEntity transaction = new TransactionEntity();
        transaction.setUser(user);
        transaction.setCard(card);
        transaction.setAmount(request.amount());
        transaction.setCurrency(request.currency());
        transaction.setMerchantName(request.merchant().name());
        transaction.setMerchantMcc(request.merchant().mcc());
        transaction.setMerchantCountry(request.merchant().countryCode());
        transaction.setStatus(TransactionStatus.INITIATED);
        transaction = transactionRepository.save(transaction);

        outboxService.publish(
                "transaction.initiated.v1",
                transaction.getId().toString(),
                new TransactionInitiatedEvent(
                        transaction.getId(),
                        user.getId(),
                        card.getId(),
                        request.amount(),
                        request.currency(),
                        OffsetDateTime.now()));

        FraudScreeningService.FraudScreeningResult fraudResult = fraudScreeningService.evaluate(request);
        transaction.setFraudDecision(fraudResult.decision());
        transaction.setFraudReasonCode(fraudResult.reasonCode());

        if (fraudResult.decision() == FraudDecision.BLOCK) {
            transaction.setStatus(TransactionStatus.BLOCKED);
            transaction.setFailureReason(fraudResult.reasonCode());
            transactionRepository.save(transaction);

            outboxService.publish(
                    "transaction.fraud.blocked.v1",
                    transaction.getId().toString(),
                    new TransactionFraudBlockedEvent(transaction.getId(), user.getId(), fraudResult.reasonCode(), OffsetDateTime.now()));

            InitiateTransactionResponse response = new InitiateTransactionResponse(
                    transaction.getId(),
                    transaction.getStatus().name(),
                    fraudResult.decision().name(),
                    null,
                    null,
                    null,
                    fraudResult.reasonCode());
            return new PrepareResult(
                    transaction.getId(),
                    transaction,
                    user.getId(),
                    user.getStripeCustomerId(),
                    null,
                    null,
                    fraudResult,
                    null,
                    false,
                    new TransactionInitiationResult(HttpStatus.UNPROCESSABLE_ENTITY, response));
        }

        if (fraudResult.decision() == FraudDecision.REVIEW) {
            transaction.setStatus(TransactionStatus.FLAGGED_REVIEW);
            transaction.setFailureReason(fraudResult.reasonCode());
            transactionRepository.save(transaction);

            outboxService.publish(
                    "transaction.fraud.flagged.v1",
                    transaction.getId().toString(),
                    new TransactionFraudFlaggedEvent(transaction.getId(), user.getId(), fraudResult.reasonCode(), OffsetDateTime.now()));

            InitiateTransactionResponse response = new InitiateTransactionResponse(
                    transaction.getId(),
                    transaction.getStatus().name(),
                    fraudResult.decision().name(),
                    null,
                    null,
                    null,
                    fraudResult.reasonCode());
            return new PrepareResult(
                    transaction.getId(),
                    transaction,
                    user.getId(),
                    user.getStripeCustomerId(),
                    null,
                    null,
                    fraudResult,
                    null,
                    false,
                    new TransactionInitiationResult(HttpStatus.ACCEPTED, response));
        }

        SpendingLimitEnforcementResult limitResult = spendingLimitEnforcementService.enforceBeforeAuthorization(
                userId,
                request.amount(),
                request.currency(),
                idempotencyKey);

        if (!limitResult.allowed()) {
            transaction.setStatus(TransactionStatus.LIMIT_BLOCKED);
            transaction.setFailureReason(limitResult.reasonCode());
            transactionRepository.save(transaction);

            outboxService.publish(
                    "transaction.limit.breached.v1",
                    transaction.getId().toString(),
                    new TransactionLimitBreachedEvent(
                            transaction.getId(),
                            userId,
                            limitResult.breachType().name(),
                            request.amount(),
                            request.currency(),
                            OffsetDateTime.now()));

            InitiateTransactionResponse response = new InitiateTransactionResponse(
                    transaction.getId(),
                    transaction.getStatus().name(),
                    FraudDecision.ALLOW.name(),
                    null,
                    null,
                    null,
                    limitResult.reasonCode());
            return new PrepareResult(
                    transaction.getId(),
                    transaction,
                    user.getId(),
                    user.getStripeCustomerId(),
                    null,
                    null,
                    fraudResult,
                    null,
                    false,
                    new TransactionInitiationResult(HttpStatus.UNPROCESSABLE_ENTITY, response));
        }

        publishNearThresholdEventsIfNeeded(transaction, userId, request.currency(), limitResult);

        BankRoutingService.RoutingDecision routingDecision = bankRoutingService.resolve(card, request.currency(), request.amount());
        transaction.setBankPartner(routingDecision.bankPartner());
        transaction.setRoutingReason(routingDecision.reason());
        transaction.setStatus(TransactionStatus.AUTHORIZATION_IN_PROGRESS);
        transactionRepository.save(transaction);

        outboxService.publish(
                "transaction.route.selected.v1",
                transaction.getId().toString(),
                new TransactionRouteSelectedEvent(
                        transaction.getId(),
                        user.getId(),
                        routingDecision.bankPartner().getPartnerCode(),
                        routingDecision.reason(),
                        OffsetDateTime.now()));

        return new PrepareResult(
                transaction.getId(),
                transaction,
                user.getId(),
                user.getStripeCustomerId(),
                dataEncryptionService.decrypt(card.getStripePaymentMethodIdEncrypted()),
                routingDecision.bankPartner().getPartnerCode(),
                fraudResult,
                routingDecision,
                limitResult.reservationCreated(),
                null);
    }

    private FinalizedAuthorization persistAuthorizationResult(
            TransactionEntity transaction,
            StripePaymentIntentPort.StripePaymentIntentResult stripeResult) {
        transaction.setStripePaymentIntentId(stripeResult.paymentIntentId());

        if (stripeResult.isAuthorized()) {
            transaction.setStatus(TransactionStatus.AUTHORIZED);
            transaction.setFailureReason(null);
        } else {
            transaction.setStatus(TransactionStatus.AUTH_FAILED);
            transaction.setFailureReason(stripeResult.failureMessage());
        }
        return new FinalizedAuthorization(transactionRepository.save(transaction));
    }

    private void persistPostAuthorizationSideEffects(
            TransactionEntity transaction,
            UUID userId,
            FraudScreeningService.FraudScreeningResult fraudResult,
            BankRoutingService.RoutingDecision routingDecision,
            StripePaymentIntentPort.StripePaymentIntentResult stripeResult) {
        outboxService.publish(
                "transaction.authorization.requested.v1",
                transaction.getId().toString(),
                new TransactionAuthorizationRequestedEvent(
                        transaction.getId(),
                        userId,
                        stripeResult.paymentIntentId(),
                        OffsetDateTime.now()));

        if (stripeResult.isAuthorized()) {
            outboxService.publish(
                    "transaction.authorized.v1",
                    transaction.getId().toString(),
                    new TransactionAuthorizedEvent(
                            transaction.getId(),
                            userId,
                            stripeResult.paymentIntentId(),
                            OffsetDateTime.now()));
        } else {
            outboxService.publish(
                    "transaction.authorization.failed.v1",
                    transaction.getId().toString(),
                    new TransactionAuthorizationFailedEvent(
                            transaction.getId(),
                            userId,
                            stripeResult.paymentIntentId(),
                            stripeResult.failureMessage(),
                            OffsetDateTime.now()));
        }

        try {
            transactionAttemptRepository.save(buildAttempt(transaction, fraudResult, routingDecision, stripeResult));
        } catch (RuntimeException ex) {
            log.error(
                    "Failed to persist transaction attempt after Stripe authorization. correlationId={}, transactionId={}, paymentIntentId={}, stripeStatus={}",
                    MDC.get("correlationId"),
                    transaction.getId(),
                    stripeResult.paymentIntentId(),
                    stripeResult.status(),
                    ex);
            throw ex;
        }
    }

    private void markAuthorizationFailedAfterStripeError(UUID transactionId, UUID userId, RuntimeException ex) {
        transactionRepository.findById(transactionId).ifPresent(transaction -> {
            transaction.setStatus(TransactionStatus.AUTH_FAILED);
            transaction.setFailureReason(ex.getMessage());
            transactionRepository.save(transaction);

            outboxService.publish(
                    "transaction.authorization.failed.v1",
                    transaction.getId().toString(),
                    new TransactionAuthorizationFailedEvent(
                            transaction.getId(),
                            userId,
                            null,
                            ex.getMessage(),
                            OffsetDateTime.now()));
        });
    }

    private <T> T inTransaction(Supplier<T> operation) {
        return transactionTemplate.execute(status -> operation.get());
    }

    private void inTransactionWithoutResult(Runnable operation) {
        transactionTemplate.executeWithoutResult(status -> operation.run());
    }

    private TransactionAttemptEntity buildAttempt(
            TransactionEntity transaction,
            FraudScreeningService.FraudScreeningResult fraudResult,
            BankRoutingService.RoutingDecision routingDecision,
            StripePaymentIntentPort.StripePaymentIntentResult stripeResult) {
        TransactionAttemptEntity attempt = new TransactionAttemptEntity();
        attempt.setTransaction(transaction);
        attempt.setAttemptNo(1);
        attempt.setDecisionSnapshot(Map.of(
                "fraudDecision", fraudResult.decision().name(),
                "fraudReasonCode", fraudResult.reasonCode(),
                "routingReason", routingDecision.reason(),
                "bankPartnerCode", routingDecision.bankPartner().getPartnerCode()));
        attempt.setStripeRequestId(stripeResult.requestId());
        attempt.setStripeStatus(stripeResult.status());
        return attempt;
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

    private String scopedStripeIdempotencyKey(UUID userId, String idempotencyKey) {
        return userId + ":" + idempotencyKey;
    }

    private void releaseLimitReservationSafely(UUID userId, String idempotencyKey) {
        try {
            spendingLimitEnforcementService.releaseReservation(userId, idempotencyKey);
        } catch (RuntimeException ex) {
            log.error(
                    "Failed to release spending limit reservation; reconciliation required. correlationId={}, userId={}, idempotencyKey={}",
                    MDC.get("correlationId"),
                    userId,
                    idempotencyKey,
                    ex);
        }
    }

    private void publishNearThresholdEventsIfNeeded(
            TransactionEntity transaction,
            UUID userId,
            String currency,
            SpendingLimitEnforcementResult limitResult) {
        int thresholdPercent = spendingLimitEnforcementService.nearThresholdPercent();
        if (limitResult.dailyNearThreshold()) {
            outboxService.publish(
                    "transaction.limit.threshold.near.v1",
                    transaction.getId().toString(),
                    new TransactionLimitThresholdNearEvent(
                            transaction.getId(),
                            userId,
                            SpendingLimitBreachType.DAILY.name(),
                            limitResult.dailyUsed(),
                            limitResult.dailyLimit(),
                            thresholdPercent,
                            currency,
                            OffsetDateTime.now()));
        }

        if (limitResult.monthlyNearThreshold()) {
            outboxService.publish(
                    "transaction.limit.threshold.near.v1",
                    transaction.getId().toString(),
                    new TransactionLimitThresholdNearEvent(
                            transaction.getId(),
                            userId,
                            SpendingLimitBreachType.MONTHLY.name(),
                            limitResult.monthlyUsed(),
                            limitResult.monthlyLimit(),
                            thresholdPercent,
                            currency,
                            OffsetDateTime.now()));
        }
    }

    public record TransactionInitiationResult(
            HttpStatus httpStatus,
            InitiateTransactionResponse response) {
    }

    private record PrepareResult(
            UUID transactionId,
            TransactionEntity transaction,
            UUID userId,
            String stripeCustomerId,
            String paymentMethodId,
            String bankPartnerCode,
            FraudScreeningService.FraudScreeningResult fraudResult,
            BankRoutingService.RoutingDecision routingDecision,
            boolean limitReservationCreated,
            TransactionInitiationResult shortCircuitResult) {
    }

    private record FinalizedAuthorization(TransactionEntity transaction) {
    }
}
