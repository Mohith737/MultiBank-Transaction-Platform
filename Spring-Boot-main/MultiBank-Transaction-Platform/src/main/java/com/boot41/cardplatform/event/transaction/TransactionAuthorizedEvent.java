package com.boot41.cardplatform.event.transaction;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionAuthorizedEvent(
        UUID transactionId,
        UUID userId,
        String stripePaymentIntentId,
        OffsetDateTime occurredAt) {
}
