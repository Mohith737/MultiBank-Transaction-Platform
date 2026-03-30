package com.boot41.cardplatform.event.dispute;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record DisputeRaisedEvent(
        UUID disputeId,
        UUID userId,
        UUID transactionId,
        String reason,
        BigDecimal amount,
        String currency,
        OffsetDateTime occurredAt) {
}
