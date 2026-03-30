package com.boot41.cardplatform.dto.ledger;

import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionHistoryRequest(
        Integer page,
        Integer size,
        OffsetDateTime fromDate,
        OffsetDateTime toDate,
        TransactionStatus status,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        String currency,
        UUID cardId,
        String q,
        Boolean includeStripeMetadata) {
}
