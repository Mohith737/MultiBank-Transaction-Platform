package com.boot41.cardplatform.service.card;

import com.boot41.cardplatform.dto.card.CardSummaryResponse;
import com.boot41.cardplatform.dto.card.ListCardsResponse;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.repository.card.CardRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CardQueryService {

    private final CardRepository cardRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public ListCardsResponse listCards(UUID userId) {
        userRepository.findById(userId).orElseThrow(() -> new com.boot41.cardplatform.exception.ResourceNotFoundException("User not found"));

        List<CardSummaryResponse> cards = cardRepository.findByUser_IdOrderByCreatedAtDesc(userId)
                .stream()
                .map(this::toSummary)
                .toList();

        return new ListCardsResponse(cards);
    }

    private CardSummaryResponse toSummary(CardEntity card) {
        return new CardSummaryResponse(
                card.getId(),
                card.getStatus().name(),
                card.getBankPartner() == null ? null : card.getBankPartner().getPartnerCode(),
                card.getCardBrand(),
                card.getLast4(),
                card.getExpMonth(),
                card.getExpYear(),
                card.isDefaultCard(),
                card.getCreatedAt(),
                card.getUpdatedAt());
    }
}
