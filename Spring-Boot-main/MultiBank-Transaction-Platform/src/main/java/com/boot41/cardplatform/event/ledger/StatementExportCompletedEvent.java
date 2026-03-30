package com.boot41.cardplatform.event.ledger;

import java.time.OffsetDateTime;
import java.util.UUID;

public record StatementExportCompletedEvent(
        UUID exportId,
        UUID userId,
        String fileName,
        OffsetDateTime expiresAt,
        OffsetDateTime occurredAt) {
}
