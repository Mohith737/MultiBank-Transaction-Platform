package com.boot41.cardplatform.dto.ledger;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record TransactionHistoryItemResponse(
        UUID transactionId,
        OffsetDateTime createdAt,
        BigDecimal amount,
        String currency,
        String status,
        String merchantName,
        String merchantMcc,
        String merchantCountry,
        String cardMasked,
        StripeMetadata stripe,
        String reason) {

    public record StripeMetadata(
            String paymentIntentId,
            String chargeId,
            Map<String, String> metadata) {
    }
}
