package com.boot41.cardplatform.service.transaction;

import com.boot41.cardplatform.entity.card.BankPartnerEntity;
import com.boot41.cardplatform.entity.card.BinRuleEntity;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.exception.BusinessRuleViolationException;
import com.boot41.cardplatform.repository.card.BinRuleRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BankRoutingService {

    private final BinRuleRepository binRuleRepository;

    public RoutingDecision resolve(CardEntity card, String currency, BigDecimal amount) {
        if (card.getBankPartner() != null && card.getBankPartner().isActive()) {
            return new RoutingDecision(card.getBankPartner(), "linked_card_partner_active");
        }

        String network = card.getCardBrand() == null ? null : card.getCardBrand().toUpperCase(Locale.ROOT);

        BinRuleEntity fallbackRule = binRuleRepository.findByActiveTrue().stream()
                .filter(rule -> rule.getBankPartner().isActive())
                .filter(rule -> network == null || rule.getCardNetwork() == null
                        || network.equalsIgnoreCase(rule.getCardNetwork()))
                .sorted(Comparator.comparingInt(BinRuleEntity::getPriority)
                        .thenComparing((BinRuleEntity r) -> r.getBinPrefix().length(), Comparator.reverseOrder()))
                .findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("No active bank route available for authorization"));

        return new RoutingDecision(fallbackRule.getBankPartner(), "fallback_active_bin_rule");
    }

    public record RoutingDecision(
            BankPartnerEntity bankPartner,
            String reason) {
    }
}
