package com.boot41.cardplatform.service.card;

import com.boot41.cardplatform.entity.card.BinRuleEntity;
import com.boot41.cardplatform.entity.card.CardTier;
import com.boot41.cardplatform.exception.BusinessRuleViolationException;
import com.boot41.cardplatform.repository.card.BinRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BinValidationService {

    private final BinRuleRepository binRuleRepository;

    public BinResolutionResult resolve(String bin) {
        return binRuleRepository.findByActiveTrue().stream()
                .filter(rule -> bin.startsWith(rule.getBinPrefix()))
                .sorted((a, b) -> {
                    int prefixOrder = Integer.compare(b.getBinPrefix().length(), a.getBinPrefix().length());
                    if (prefixOrder != 0) {
                        return prefixOrder;
                    }
                    return Integer.compare(a.getPriority(), b.getPriority());
                })
                .findFirst()
                .map(rule -> new BinResolutionResult(
                        rule.getBankPartner(),
                        rule.getBinPrefix(),
                        rule.getCardNetwork(),
                        rule.getCardTier()))
                .orElseThrow(() -> new BusinessRuleViolationException("BIN is not supported by any active bank partner"));
    }

    public record BinResolutionResult(
            com.boot41.cardplatform.entity.card.BankPartnerEntity bankPartner,
            String matchedBinPrefix,
            String cardNetwork,
            CardTier cardTier) {
    }
}
