package com.boot41.cardplatform.event.transaction;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionAuthorizationFailedEvent(
        UUID transactionId,
        UUID userId,
        String stripePaymentIntentId,
        String reason,
        OffsetDateTime occurredAt) {
}
