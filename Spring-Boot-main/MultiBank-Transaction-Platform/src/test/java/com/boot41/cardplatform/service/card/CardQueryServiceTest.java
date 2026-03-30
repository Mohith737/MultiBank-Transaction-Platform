package com.boot41.cardplatform.service.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.entity.card.BankPartnerEntity;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.card.CardStatus;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CardQueryServiceTest {

    @Mock
    private CardRepository cardRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CardQueryService cardQueryService;

    @Test
    void listCards_returnsSafeSummariesForAuthenticatedUser() {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        UserEntity user = new UserEntity();
        user.setId(userId);

        BankPartnerEntity partner = new BankPartnerEntity();
        partner.setPartnerCode("CHASE_US");

        CardEntity card = new CardEntity();
        card.setId(cardId);
        card.setUser(user);
        card.setBankPartner(partner);
        card.setCardBrand("visa");
        card.setLast4("4242");
        card.setExpMonth(12);
        card.setExpYear(2030);
        card.setStatus(CardStatus.LINKED);
        card.setDefaultCard(true);
        card.setCreatedAt(OffsetDateTime.now());

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cardRepository.findByUser_IdOrderByCreatedAtDesc(userId)).thenReturn(List.of(card));

        var response = cardQueryService.listCards(userId);

        assertEquals(1, response.cards().size());
        assertEquals(cardId, response.cards().get(0).cardId());
        assertEquals("CHASE_US", response.cards().get(0).bankPartnerCode());
        assertEquals("4242", response.cards().get(0).last4());
        assertTrue(response.cards().get(0).defaultCard());
    }
}
