package com.boot41.cardplatform.event.transaction;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionRouteSelectedEvent(
        UUID transactionId,
        UUID userId,
        String bankPartnerCode,
        String reason,
        OffsetDateTime occurredAt) {
}
