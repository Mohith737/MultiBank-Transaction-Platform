package com.boot41.cardplatform.service.card;

import com.boot41.cardplatform.dto.card.LinkCardRequest;
import com.boot41.cardplatform.dto.card.LinkCardResponse;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.card.CardStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.event.card.CardLinkedEvent;
import com.boot41.cardplatform.exception.ForbiddenOperationException;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.idempotency.IdempotencyReplay;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.stripe.card.StripePaymentMethodPort;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.security.crypto.DataEncryptionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CardLinkingService {

    private static final String IDEMPOTENCY_SCOPE = "CARD_LINK";

    private final UserRepository userRepository;
    private final CardRepository cardRepository;
    private final BinValidationService binValidationService;
    private final StripePaymentMethodPort stripePaymentMethodPort;
    private final DataEncryptionService dataEncryptionService;
    private final IdempotencyService idempotencyService;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    @Transactional
    public LinkCardResponse linkCard(UUID userId, LinkCardRequest request, String idempotencyKey) {
        String requestPayload = toJson(request);
        Optional<IdempotencyReplay> replay = idempotencyService.begin(IDEMPOTENCY_SCOPE, idempotencyKey, requestPayload);
        if (replay.isPresent()) {
            return fromJson(replay.get().responseBody(), LinkCardResponse.class);
        }

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenOperationException("User is not eligible to link cards until account is ACTIVE");
        }
        if (user.getStripeCustomerId() == null || user.getStripeCustomerId().isBlank()) {
            throw new ResourceNotFoundException("Stripe customer not found for user");
        }

        BinValidationService.BinResolutionResult binResolution = binValidationService.resolve(request.bin());

        StripePaymentMethodPort.StripePaymentMethodResult stripeResult = stripePaymentMethodPort.retrieveAndAttach(
                user.getStripeCustomerId(),
                request.stripePaymentMethodId(),
                idempotencyKey);

        String fingerprintHash = hashNullable(stripeResult.fingerprint());
        if (fingerprintHash != null && cardRepository.existsByUserIdAndCardFingerprintHashAndStatus(
                userId, fingerprintHash, CardStatus.LINKED)) {
            throw new IllegalArgumentException("Card is already linked for this user");
        }

        if (request.setAsDefault()) {
            cardRepository.clearDefaultForUser(userId, CardStatus.LINKED);
        }

        CardEntity card = new CardEntity();
        card.setUser(user);
        card.setBankPartner(binResolution.bankPartner());
        card.setStripePaymentMethodIdEncrypted(dataEncryptionService.encrypt(stripeResult.paymentMethodId()));
        card.setStripePaymentMethodIdHash(hash(stripeResult.paymentMethodId()));
        card.setCardFingerprintEncrypted(dataEncryptionService.encrypt(stripeResult.fingerprint()));
        card.setCardFingerprintHash(fingerprintHash);
        card.setCardBrand(stripeResult.brand());
        card.setLast4(stripeResult.last4());
        card.setExpMonth(stripeResult.expMonth());
        card.setExpYear(stripeResult.expYear());
        card.setCardTier(binResolution.cardTier());
        card.setStatus(CardStatus.LINKED);
        card.setDefaultCard(request.setAsDefault());
        card = cardRepository.save(card);

        outboxService.publish(
                "card.linked.v1",
                card.getId().toString(),
                new CardLinkedEvent(
                        card.getId(),
                        user.getId(),
                        binResolution.bankPartner().getPartnerCode(),
                        card.getCardBrand(),
                        card.getLast4(),
                        OffsetDateTime.now()));

        LinkCardResponse response = new LinkCardResponse(
                card.getId(),
                card.getStatus().name(),
                binResolution.bankPartner().getPartnerCode(),
                card.getCardBrand(),
                card.getLast4(),
                card.getExpMonth(),
                card.getExpYear(),
                stripeResult.paymentMethodId(),
                "Card linked successfully.");

        idempotencyService.complete(IDEMPOTENCY_SCOPE, idempotencyKey, 201, toJson(response));
        return response;
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to hash value", ex);
        }
    }

    private String hashNullable(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return hash(value);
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
