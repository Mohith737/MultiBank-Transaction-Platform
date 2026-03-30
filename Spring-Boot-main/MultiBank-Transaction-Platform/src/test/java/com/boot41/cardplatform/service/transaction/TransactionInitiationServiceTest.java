package com.boot41.cardplatform.service.transaction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.dto.transaction.InitiateTransactionRequest;
import com.boot41.cardplatform.dto.transaction.InitiateTransactionResponse;
import com.boot41.cardplatform.dto.transaction.MerchantInfoDto;
import com.boot41.cardplatform.entity.card.BankPartnerEntity;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.card.CardStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.entity.transaction.FraudDecision;
import com.boot41.cardplatform.entity.transaction.TransactionAttemptEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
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
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class TransactionInitiationServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CardRepository cardRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private TransactionAttemptRepository transactionAttemptRepository;

    @Mock
    private FraudScreeningService fraudScreeningService;

    @Mock
    private BankRoutingService bankRoutingService;

    @Mock
    private StripePaymentIntentPort stripePaymentIntentPort;

    @Mock
    private DataEncryptionService dataEncryptionService;

    @Mock
    private SpendingLimitEnforcementService spendingLimitEnforcementService;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private OutboxService outboxService;

    @InjectMocks
    private TransactionInitiationService transactionInitiationService;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        PlatformTransactionManager transactionManager = org.mockito.Mockito.mock(PlatformTransactionManager.class);
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        transactionInitiationService = new TransactionInitiationService(
                userRepository,
                cardRepository,
                transactionRepository,
                transactionAttemptRepository,
                fraudScreeningService,
                bankRoutingService,
                stripePaymentIntentPort,
                dataEncryptionService,
                spendingLimitEnforcementService,
                idempotencyService,
                outboxService,
                objectMapper,
                transactionManager);
        lenient().when(spendingLimitEnforcementService.enforceBeforeAuthorization(any(), any(), any(), any()))
                .thenReturn(allowedLimitResult());
    }

    @Test
    void initiateTransaction_allowPath_authorizesSuccessfully() {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setStripeCustomerId("cus_123");

        BankPartnerEntity partner = new BankPartnerEntity();
        partner.setPartnerCode("CHASE_US");
        partner.setActive(true);

        CardEntity card = new CardEntity();
        card.setId(cardId);
        card.setUser(user);
        card.setStatus(CardStatus.LINKED);
        card.setCardBrand("visa");
        card.setBankPartner(partner);
        card.setStripePaymentMethodIdEncrypted("enc_pm");

        InitiateTransactionRequest request = new InitiateTransactionRequest(
                cardId,
                BigDecimal.valueOf(120.50),
                "USD",
                new MerchantInfoDto("Acme Store", "5411", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cardRepository.findByIdAndUser_IdAndStatus(cardId, userId, CardStatus.LINKED)).thenReturn(Optional.of(card));
        when(transactionRepository.save(any())).thenAnswer(invocation -> {
            TransactionEntity tx = invocation.getArgument(0);
            if (tx.getId() == null) {
                tx.setId(UUID.randomUUID());
            }
            return tx;
        });
        when(fraudScreeningService.evaluate(request))
                .thenReturn(new FraudScreeningService.FraudScreeningResult(FraudDecision.ALLOW, "passed"));
        when(bankRoutingService.resolve(card, "USD", BigDecimal.valueOf(120.50)))
                .thenReturn(new BankRoutingService.RoutingDecision(partner, "linked_card_partner_active"));
        when(dataEncryptionService.decrypt("enc_pm")).thenReturn("pm_123");
        when(stripePaymentIntentPort.createAndConfirm(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new StripePaymentIntentPort.StripePaymentIntentResult(
                        "pi_123", "succeeded", "sec_123", null, null, "req_123"));

        var result = transactionInitiationService.initiateTransaction(userId, request, "idem-1");

        assertEquals(HttpStatus.CREATED, result.httpStatus());
        assertEquals("AUTHORIZED", result.response().status());
        assertEquals("ALLOW", result.response().fraudDecision());
        assertEquals("pi_123", result.response().stripePaymentIntentId());
        verify(stripePaymentIntentPort).createAndConfirm(
                any(),
                any(),
                any(),
                any(),
                eq(userId + ":idem-1"),
                any(),
                any());
        ArgumentCaptor<TransactionAttemptEntity> attemptCaptor = ArgumentCaptor.forClass(TransactionAttemptEntity.class);
        verify(transactionAttemptRepository).save(attemptCaptor.capture());
        assertEquals("ALLOW", attemptCaptor.getValue().getDecisionSnapshot().get("fraudDecision"));
        assertEquals("passed", attemptCaptor.getValue().getDecisionSnapshot().get("fraudReasonCode"));
        verify(idempotencyService).complete(any(), eq("idem-1"), eq(201), any());
    }

    @Test
    void initiateTransaction_blockedFraud_returns422AndSkipsStripe() {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setStripeCustomerId("cus_123");

        CardEntity card = new CardEntity();
        card.setId(cardId);
        card.setUser(user);
        card.setStatus(CardStatus.LINKED);

        InitiateTransactionRequest request = new InitiateTransactionRequest(
                cardId,
                BigDecimal.valueOf(9000),
                "USD",
                new MerchantInfoDto("Acme Store", "5411", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cardRepository.findByIdAndUser_IdAndStatus(cardId, userId, CardStatus.LINKED)).thenReturn(Optional.of(card));
        when(transactionRepository.save(any())).thenAnswer(invocation -> {
            TransactionEntity tx = invocation.getArgument(0);
            if (tx.getId() == null) {
                tx.setId(UUID.randomUUID());
            }
            return tx;
        });
        when(fraudScreeningService.evaluate(request))
                .thenReturn(new FraudScreeningService.FraudScreeningResult(FraudDecision.BLOCK, "amount_over_hard_limit"));

        var result = transactionInitiationService.initiateTransaction(userId, request, "idem-2");

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, result.httpStatus());
        assertEquals("BLOCKED", result.response().status());
        assertEquals("BLOCK", result.response().fraudDecision());
        verify(stripePaymentIntentPort, never()).createAndConfirm(any(), any(), any(), any(), any(), any(), any());
        verify(idempotencyService).complete(any(), eq("idem-2"), eq(422), any());
    }

    @Test
    void initiateTransaction_reviewFraud_returns202AndSkipsStripe() {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setStripeCustomerId("cus_123");

        CardEntity card = new CardEntity();
        card.setId(cardId);
        card.setUser(user);
        card.setStatus(CardStatus.LINKED);

        InitiateTransactionRequest request = new InitiateTransactionRequest(
                cardId,
                BigDecimal.valueOf(2000),
                "USD",
                new MerchantInfoDto("Acme Store", "5411", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cardRepository.findByIdAndUser_IdAndStatus(cardId, userId, CardStatus.LINKED)).thenReturn(Optional.of(card));
        when(transactionRepository.save(any())).thenAnswer(invocation -> {
            TransactionEntity tx = invocation.getArgument(0);
            if (tx.getId() == null) {
                tx.setId(UUID.randomUUID());
            }
            return tx;
        });
        when(fraudScreeningService.evaluate(request))
                .thenReturn(new FraudScreeningService.FraudScreeningResult(FraudDecision.REVIEW, "amount_over_review_threshold"));

        var result = transactionInitiationService.initiateTransaction(userId, request, "idem-3");

        assertEquals(HttpStatus.ACCEPTED, result.httpStatus());
        assertEquals("FLAGGED_REVIEW", result.response().status());
        assertEquals("REVIEW", result.response().fraudDecision());
        verify(stripePaymentIntentPort, never()).createAndConfirm(any(), any(), any(), any(), any(), any(), any());
        verify(idempotencyService).complete(any(), eq("idem-3"), eq(202), any());
    }

    @Test
    void initiateTransaction_limitBreached_returns422AndSkipsStripe() {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setStripeCustomerId("cus_123");

        CardEntity card = new CardEntity();
        card.setId(cardId);
        card.setUser(user);
        card.setStatus(CardStatus.LINKED);

        InitiateTransactionRequest request = new InitiateTransactionRequest(
                cardId,
                BigDecimal.valueOf(2000),
                "USD",
                new MerchantInfoDto("Acme Store", "5411", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cardRepository.findByIdAndUser_IdAndStatus(cardId, userId, CardStatus.LINKED)).thenReturn(Optional.of(card));
        when(transactionRepository.save(any())).thenAnswer(invocation -> {
            TransactionEntity tx = invocation.getArgument(0);
            if (tx.getId() == null) {
                tx.setId(UUID.randomUUID());
            }
            return tx;
        });
        when(fraudScreeningService.evaluate(request))
                .thenReturn(new FraudScreeningService.FraudScreeningResult(FraudDecision.ALLOW, "passed"));
        when(spendingLimitEnforcementService.enforceBeforeAuthorization(userId, request.amount(), request.currency(), "idem-limit-1"))
                .thenReturn(new SpendingLimitEnforcementResult(
                        false,
                        SpendingLimitBreachType.DAILY,
                        "daily_limit_exceeded",
                        false,
                        BigDecimal.valueOf(12000),
                        BigDecimal.valueOf(50000),
                        BigDecimal.valueOf(12000),
                        BigDecimal.valueOf(100000),
                        false,
                        false));

        var result = transactionInitiationService.initiateTransaction(userId, request, "idem-limit-1");

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, result.httpStatus());
        assertEquals("LIMIT_BLOCKED", result.response().status());
        assertEquals("daily_limit_exceeded", result.response().reason());
        verify(stripePaymentIntentPort, never()).createAndConfirm(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void initiateTransaction_idempotencyReplay_returnsStoredResponse() throws Exception {
        InitiateTransactionResponse prior = new InitiateTransactionResponse(
                UUID.randomUUID(),
                TransactionStatus.AUTHORIZED.name(),
                FraudDecision.ALLOW.name(),
                new InitiateTransactionResponse.RoutingInfo("CHASE_US", "linked_card_partner_active"),
                "pi_123",
                "sec_123",
                null);

        when(idempotencyService.begin(any(), any(), any()))
                .thenReturn(Optional.of(new IdempotencyReplay(201, objectMapper.writeValueAsString(prior))));

        InitiateTransactionRequest request = new InitiateTransactionRequest(
                UUID.randomUUID(),
                BigDecimal.valueOf(100),
                "USD",
                new MerchantInfoDto("Acme Store", "5411", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC);

        var result = transactionInitiationService.initiateTransaction(UUID.randomUUID(), request, "idem-4");

        assertEquals(HttpStatus.CREATED, result.httpStatus());
        assertEquals(prior.transactionId(), result.response().transactionId());
        verify(userRepository, never()).findById(any());
    }

    @Test
    void initiateTransaction_postAuthorizationSideEffectFailure_stillReturnsCreated() {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setStripeCustomerId("cus_123");

        BankPartnerEntity partner = new BankPartnerEntity();
        partner.setPartnerCode("CHASE_US");
        partner.setActive(true);

        CardEntity card = new CardEntity();
        card.setId(cardId);
        card.setUser(user);
        card.setStatus(CardStatus.LINKED);
        card.setCardBrand("visa");
        card.setBankPartner(partner);
        card.setStripePaymentMethodIdEncrypted("enc_pm");

        InitiateTransactionRequest request = new InitiateTransactionRequest(
                cardId,
                BigDecimal.valueOf(126.75),
                "USD",
                new MerchantInfoDto("Acme Store", "5411", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cardRepository.findByIdAndUser_IdAndStatus(cardId, userId, CardStatus.LINKED)).thenReturn(Optional.of(card));
        when(transactionRepository.save(any())).thenAnswer(invocation -> {
            TransactionEntity tx = invocation.getArgument(0);
            if (tx.getId() == null) {
                tx.setId(UUID.randomUUID());
            }
            return tx;
        });
        when(fraudScreeningService.evaluate(request))
                .thenReturn(new FraudScreeningService.FraudScreeningResult(FraudDecision.ALLOW, "passed"));
        when(bankRoutingService.resolve(card, "USD", BigDecimal.valueOf(126.75)))
                .thenReturn(new BankRoutingService.RoutingDecision(partner, "linked_card_partner_active"));
        when(dataEncryptionService.decrypt("enc_pm")).thenReturn("pm_123");
        when(stripePaymentIntentPort.createAndConfirm(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new StripePaymentIntentPort.StripePaymentIntentResult(
                        "pi_456", "succeeded", "sec_456", null, null, "req_456"));
        doAnswer(invocation -> {
            String topic = invocation.getArgument(0);
            if ("transaction.authorization.requested.v1".equals(topic)) {
                throw new RuntimeException("outbox write failed");
            }
            return null;
        }).when(outboxService).publish(any(), any(), any());

        var result = transactionInitiationService.initiateTransaction(userId, request, "idem-5");

        assertEquals(HttpStatus.CREATED, result.httpStatus());
        assertEquals("AUTHORIZED", result.response().status());
        assertEquals("pi_456", result.response().stripePaymentIntentId());
        verify(idempotencyService).complete(any(), eq("idem-5"), eq(201), any());
    }

    private SpendingLimitEnforcementResult allowedLimitResult() {
        return new SpendingLimitEnforcementResult(
                true,
                SpendingLimitBreachType.NONE,
                null,
                true,
                BigDecimal.valueOf(100),
                BigDecimal.valueOf(1000),
                BigDecimal.valueOf(12000),
                BigDecimal.valueOf(100000),
                false,
                false);
    }
}
