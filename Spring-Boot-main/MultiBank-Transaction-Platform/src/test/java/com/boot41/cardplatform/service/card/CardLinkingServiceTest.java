package com.boot41.cardplatform.service.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.dto.card.LinkCardRequest;
import com.boot41.cardplatform.dto.card.LinkCardResponse;
import com.boot41.cardplatform.entity.card.BankPartnerEntity;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.card.CardTier;
import com.boot41.cardplatform.entity.card.CardStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.exception.ForbiddenOperationException;
import com.boot41.cardplatform.idempotency.IdempotencyReplay;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.stripe.card.StripePaymentMethodPort;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.security.crypto.DataEncryptionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CardLinkingServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CardRepository cardRepository;

    @Mock
    private BinValidationService binValidationService;

    @Mock
    private StripePaymentMethodPort stripePaymentMethodPort;

    @Mock
    private DataEncryptionService dataEncryptionService;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private OutboxService outboxService;

    @InjectMocks
    private CardLinkingService cardLinkingService;

    @BeforeEach
    void setUp() {
        cardLinkingService = new CardLinkingService(
                userRepository,
                cardRepository,
                binValidationService,
                stripePaymentMethodPort,
                dataEncryptionService,
                idempotencyService,
                outboxService,
                new ObjectMapper().findAndRegisterModules());
    }

    @Test
    void linkCard_happyPath_returnsCreatedResponse() {
        UUID userId = UUID.randomUUID();
        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setStripeCustomerId("cus_123");

        BankPartnerEntity partner = new BankPartnerEntity();
        partner.setPartnerCode("CHASE_US");

        LinkCardRequest request = new LinkCardRequest(
                "pm_card_visa",
                "424242",
                true);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(binValidationService.resolve(request.bin()))
                .thenReturn(new BinValidationService.BinResolutionResult(partner, "424242", "VISA", CardTier.CLASSIC));
        when(stripePaymentMethodPort.retrieveAndAttach(any(), any(), any()))
                .thenReturn(new StripePaymentMethodPort.StripePaymentMethodResult(
                        "pm_123", "visa", "4242", 12, 2030, "fp_123"));
        when(dataEncryptionService.encrypt("pm_123")).thenReturn("enc_pm");
        when(dataEncryptionService.encrypt("fp_123")).thenReturn("enc_fp");
        when(cardRepository.existsByUserIdAndCardFingerprintHashAndStatus(any(), any(), any())).thenReturn(false);
        when(cardRepository.save(any())).thenAnswer(invocation -> {
            CardEntity entity = invocation.getArgument(0);
            entity.setId(UUID.randomUUID());
            entity.setStatus(CardStatus.LINKED);
            return entity;
        });

        LinkCardResponse response = cardLinkingService.linkCard(userId, request, "idem-1");

        assertEquals("LINKED", response.status());
        assertEquals("CHASE_US", response.bankPartnerCode());
        assertEquals("pm_123", response.stripePaymentMethodId());
        verify(cardRepository).clearDefaultForUser(userId, CardStatus.LINKED);
        verify(outboxService).publish(any(), any(), any());
        verify(idempotencyService).complete(any(), any(), any(Integer.class), any());
    }

    @Test
    void linkCard_nonActiveUser_throwsForbidden() {
        UUID userId = UUID.randomUUID();
        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.PENDING_KYC);

        LinkCardRequest request = new LinkCardRequest(
                "pm_card_visa",
                "424242",
                false);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThrows(ForbiddenOperationException.class, () -> cardLinkingService.linkCard(userId, request, "idem-2"));

        verify(cardRepository, never()).save(any());
        verify(outboxService, never()).publish(any(), any(), any());
    }

    @Test
    void linkCard_replay_returnsPriorResponse() throws Exception {
        LinkCardResponse prior = new LinkCardResponse(
                UUID.randomUUID(), "LINKED", "CHASE_US", "visa", "4242", 12, 2030, "pm_123", "Card linked successfully.");
        String priorJson = new ObjectMapper().findAndRegisterModules().writeValueAsString(prior);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.of(new IdempotencyReplay(201, priorJson)));

        LinkCardRequest request = new LinkCardRequest(
                "pm_card_visa",
                "424242",
                true);

        LinkCardResponse response = cardLinkingService.linkCard(UUID.randomUUID(), request, "idem-3");
        assertEquals(prior.cardId(), response.cardId());
    }

    @Test
    void linkCard_setAsDefaultFalse_doesNotClearExistingDefault() {
        UUID userId = UUID.randomUUID();
        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setStripeCustomerId("cus_123");

        BankPartnerEntity partner = new BankPartnerEntity();
        partner.setPartnerCode("CHASE_US");

        LinkCardRequest request = new LinkCardRequest("pm_abc123", "424242", false);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(binValidationService.resolve("424242"))
                .thenReturn(new BinValidationService.BinResolutionResult(partner, "424242", "VISA", CardTier.CLASSIC));
        when(stripePaymentMethodPort.retrieveAndAttach(eq("cus_123"), eq("pm_abc123"), eq("idem-5")))
                .thenReturn(new StripePaymentMethodPort.StripePaymentMethodResult(
                        "pm_abc123", "visa", "4242", 12, 2030, "fp_new"));
        when(dataEncryptionService.encrypt("pm_abc123")).thenReturn("enc_pm");
        when(dataEncryptionService.encrypt("fp_new")).thenReturn("enc_fp");
        when(cardRepository.existsByUserIdAndCardFingerprintHashAndStatus(eq(userId), any(), eq(CardStatus.LINKED)))
                .thenReturn(false);
        when(cardRepository.save(any())).thenAnswer(invocation -> {
            CardEntity entity = invocation.getArgument(0);
            entity.setId(UUID.randomUUID());
            entity.setStatus(CardStatus.LINKED);
            return entity;
        });

        cardLinkingService.linkCard(userId, request, "idem-5");

        verify(cardRepository, never()).clearDefaultForUser(any(), any());
    }

    @Test
    void linkCard_sameUserDuplicateFingerprint_throwsBadRequest() {
        UUID userId = UUID.randomUUID();
        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setStripeCustomerId("cus_123");

        BankPartnerEntity partner = new BankPartnerEntity();
        partner.setPartnerCode("CHASE_US");

        LinkCardRequest request = new LinkCardRequest("pm_abc123", "424242", true);

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(binValidationService.resolve("424242"))
                .thenReturn(new BinValidationService.BinResolutionResult(partner, "424242", "VISA", CardTier.CLASSIC));
        when(stripePaymentMethodPort.retrieveAndAttach(eq("cus_123"), eq("pm_abc123"), eq("idem-4")))
                .thenReturn(new StripePaymentMethodPort.StripePaymentMethodResult(
                        "pm_abc123", "visa", "4242", 12, 2030, "fp_dup"));
        when(cardRepository.existsByUserIdAndCardFingerprintHashAndStatus(eq(userId), any(), eq(CardStatus.LINKED)))
                .thenReturn(true);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> cardLinkingService.linkCard(userId, request, "idem-4"));

        assertEquals("Card is already linked for this user", ex.getMessage());
        verify(cardRepository, never()).save(any());
    }
}
