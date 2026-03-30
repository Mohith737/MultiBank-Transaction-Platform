package com.boot41.cardplatform.service.transaction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.entity.card.BankPartnerEntity;
import com.boot41.cardplatform.entity.card.BinRuleEntity;
import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.exception.BusinessRuleViolationException;
import com.boot41.cardplatform.repository.card.BinRuleRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BankRoutingServiceTest {

    @Mock
    private BinRuleRepository binRuleRepository;

    @InjectMocks
    private BankRoutingService bankRoutingService;

    @Test
    void resolve_activeLinkedPartner_returnsLinkedPartner() {
        CardEntity card = new CardEntity();
        card.setCardBrand("visa");

        BankPartnerEntity linked = new BankPartnerEntity();
        linked.setPartnerCode("CHASE_US");
        linked.setActive(true);
        card.setBankPartner(linked);

        var result = bankRoutingService.resolve(card, "USD", BigDecimal.TEN);

        assertEquals("CHASE_US", result.bankPartner().getPartnerCode());
        assertEquals("linked_card_partner_active", result.reason());
    }

    @Test
    void resolve_inactiveLinkedPartner_fallsBackToBinRule() {
        CardEntity card = new CardEntity();
        card.setCardBrand("visa");

        BankPartnerEntity inactive = new BankPartnerEntity();
        inactive.setPartnerCode("OLD_BANK");
        inactive.setActive(false);
        card.setBankPartner(inactive);

        BankPartnerEntity fallback = new BankPartnerEntity();
        fallback.setPartnerCode("BOFA_US");
        fallback.setActive(true);

        BinRuleEntity rule = new BinRuleEntity();
        rule.setBankPartner(fallback);
        rule.setActive(true);
        rule.setPriority(1);
        rule.setBinPrefix("424242");
        rule.setCardNetwork("VISA");

        when(binRuleRepository.findByActiveTrue()).thenReturn(List.of(rule));

        var result = bankRoutingService.resolve(card, "USD", BigDecimal.TEN);

        assertEquals("BOFA_US", result.bankPartner().getPartnerCode());
        assertEquals("fallback_active_bin_rule", result.reason());
    }

    @Test
    void resolve_noRoutes_throwsBusinessRuleViolation() {
        CardEntity card = new CardEntity();
        card.setCardBrand("visa");

        BankPartnerEntity inactive = new BankPartnerEntity();
        inactive.setPartnerCode("OLD_BANK");
        inactive.setActive(false);
        card.setBankPartner(inactive);

        when(binRuleRepository.findByActiveTrue()).thenReturn(List.of());

        assertThrows(BusinessRuleViolationException.class,
                () -> bankRoutingService.resolve(card, "USD", BigDecimal.TEN));
    }
}
