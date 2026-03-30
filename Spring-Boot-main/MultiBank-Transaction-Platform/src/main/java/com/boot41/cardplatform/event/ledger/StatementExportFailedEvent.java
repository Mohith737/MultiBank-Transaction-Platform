package com.boot41.cardplatform.event.ledger;

import java.time.OffsetDateTime;
import java.util.UUID;

public record StatementExportFailedEvent(
        UUID exportId,
        UUID userId,
        String reason,
        OffsetDateTime occurredAt) {
}
