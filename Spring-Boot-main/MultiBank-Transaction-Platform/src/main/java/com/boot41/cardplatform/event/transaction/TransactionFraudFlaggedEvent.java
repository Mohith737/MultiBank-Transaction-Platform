package com.boot41.cardplatform.event.transaction;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionFraudFlaggedEvent(
        UUID transactionId,
        UUID userId,
        String reason,
        OffsetDateTime occurredAt) {
}
