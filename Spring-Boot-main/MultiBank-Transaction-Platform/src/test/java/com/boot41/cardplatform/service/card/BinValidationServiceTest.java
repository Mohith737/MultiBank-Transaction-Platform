package com.boot41.cardplatform.service.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.entity.card.BankPartnerEntity;
import com.boot41.cardplatform.entity.card.BinRuleEntity;
import com.boot41.cardplatform.exception.BusinessRuleViolationException;
import com.boot41.cardplatform.repository.card.BinRuleRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BinValidationServiceTest {

    @Mock
    private BinRuleRepository binRuleRepository;

    @InjectMocks
    private BinValidationService binValidationService;

    @Test
    void resolve_prefersLongestPrefix() {
        BankPartnerEntity partner = new BankPartnerEntity();
        partner.setPartnerCode("CHASE_US");

        BinRuleEntity six = new BinRuleEntity();
        six.setBinPrefix("424242");
        six.setPriority(10);
        six.setCardNetwork("VISA");
        six.setBankPartner(partner);

        BinRuleEntity eight = new BinRuleEntity();
        eight.setBinPrefix("42424242");
        eight.setPriority(20);
        eight.setCardNetwork("VISA");
        eight.setBankPartner(partner);

        when(binRuleRepository.findByActiveTrue()).thenReturn(List.of(six, eight));

        BinValidationService.BinResolutionResult result = binValidationService.resolve("4242424212345678");

        assertEquals("42424242", result.matchedBinPrefix());
        assertEquals("CHASE_US", result.bankPartner().getPartnerCode());
    }

    @Test
    void resolve_unsupportedBin_throws422Exception() {
        when(binRuleRepository.findByActiveTrue()).thenReturn(List.of());

        assertThrows(BusinessRuleViolationException.class, () -> binValidationService.resolve("4000001234567890"));
    }
}
