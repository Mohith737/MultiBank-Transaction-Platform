package com.boot41.cardplatform.event.transaction;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionInitiatedEvent(
        UUID transactionId,
        UUID userId,
        UUID cardId,
        BigDecimal amount,
        String currency,
        OffsetDateTime occurredAt) {
}
