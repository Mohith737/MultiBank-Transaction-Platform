package com.boot41.cardplatform.service.ledger;

import com.boot41.cardplatform.dto.ledger.CreateStatementExportRequest;
import com.boot41.cardplatform.dto.ledger.TransactionHistoryRequest;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class LedgerQueryValidator {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public ValidatedHistoryQuery validateHistory(TransactionHistoryRequest request) {
        int page = request.page() == null ? DEFAULT_PAGE : request.page();
        int size = request.size() == null ? DEFAULT_SIZE : request.size();
        validateRanges(page, size, request.fromDate(), request.toDate(), request.minAmount(), request.maxAmount());

        String currency = normalizeCurrency(request.currency());
        boolean includeStripeMetadata = Boolean.TRUE.equals(request.includeStripeMetadata());
        String query = normalizeQuery(request.q());

        return new ValidatedHistoryQuery(
                page,
                size,
                request.fromDate(),
                request.toDate(),
                request.status(),
                request.minAmount(),
                request.maxAmount(),
                currency,
                request.cardId(),
                query,
                includeStripeMetadata);
    }

    public ValidatedExportFilters validateExportFilters(CreateStatementExportRequest.Filters filters) {
        if (filters == null) {
            throw new IllegalArgumentException("filters are required");
        }

        validateRanges(0, 1, filters.fromDate(), filters.toDate(), filters.minAmount(), filters.maxAmount());

        return new ValidatedExportFilters(
                filters.fromDate(),
                filters.toDate(),
                filters.status(),
                filters.minAmount(),
                filters.maxAmount(),
                normalizeCurrency(filters.currency()),
                filters.cardId(),
                normalizeQuery(filters.q()));
    }

    private void validateRanges(
            int page,
            int size,
            OffsetDateTime fromDate,
            OffsetDateTime toDate,
            BigDecimal minAmount,
            BigDecimal maxAmount) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be greater than or equal to 0");
        }
        if (size <= 0 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("fromDate must not be after toDate");
        }
        if (minAmount != null && minAmount.signum() < 0) {
            throw new IllegalArgumentException("minAmount must be non-negative");
        }
        if (maxAmount != null && maxAmount.signum() < 0) {
            throw new IllegalArgumentException("maxAmount must be non-negative");
        }
        if (minAmount != null && maxAmount != null && minAmount.compareTo(maxAmount) > 0) {
            throw new IllegalArgumentException("minAmount must not be greater than maxAmount");
        }
    }

    private String normalizeCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            return null;
        }
        String normalized = currency.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("^[A-Z]{3}$")) {
            throw new IllegalArgumentException("currency must be a 3-letter ISO code");
        }
        return normalized;
    }

    private String normalizeQuery(String q) {
        if (q == null) {
            return null;
        }
        String trimmed = q.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > 120) {
            throw new IllegalArgumentException("q must be 120 characters or fewer");
        }
        return trimmed;
    }

    public record ValidatedHistoryQuery(
            int page,
            int size,
            OffsetDateTime fromDate,
            OffsetDateTime toDate,
            com.boot41.cardplatform.entity.transaction.TransactionStatus status,
            BigDecimal minAmount,
            BigDecimal maxAmount,
            String currency,
            java.util.UUID cardId,
            String q,
            boolean includeStripeMetadata) {
    }

    public record ValidatedExportFilters(
            OffsetDateTime fromDate,
            OffsetDateTime toDate,
            java.util.List<com.boot41.cardplatform.entity.transaction.TransactionStatus> statuses,
            BigDecimal minAmount,
            BigDecimal maxAmount,
            String currency,
            java.util.UUID cardId,
            String q) {
    }
}
