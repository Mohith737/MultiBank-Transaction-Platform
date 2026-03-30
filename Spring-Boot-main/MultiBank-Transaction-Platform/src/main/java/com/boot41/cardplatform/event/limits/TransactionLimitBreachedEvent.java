package com.boot41.cardplatform.event.limits;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionLimitBreachedEvent(
        UUID transactionId,
        UUID userId,
        String breachType,
        BigDecimal amount,
        String currency,
        OffsetDateTime occurredAt) {
}
