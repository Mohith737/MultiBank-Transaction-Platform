package com.boot41.cardplatform.service.limits;

import com.boot41.cardplatform.dto.limits.UpsertSpendingLimitRequest;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class SpendingLimitValidator {

    private static final Pattern CURRENCY_PATTERN = Pattern.compile("^[A-Z]{3}$");

    public void validate(UpsertSpendingLimitRequest request) {
        if (request.dailyLimit().compareTo(request.perTransactionLimit()) < 0) {
            throw new IllegalArgumentException("dailyLimit must be greater than or equal to perTransactionLimit");
        }
        if (request.monthlyLimit().compareTo(request.dailyLimit()) < 0) {
            throw new IllegalArgumentException("monthlyLimit must be greater than or equal to dailyLimit");
        }
    }

    public String normalizeCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException("currency is required");
        }
        String normalized = currency.trim().toUpperCase(Locale.ROOT);
        if (!CURRENCY_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException("currency must be a 3-letter ISO code");
        }
        return normalized;
    }
}
