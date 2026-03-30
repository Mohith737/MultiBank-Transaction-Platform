package com.boot41.cardplatform.event.ledger;

import java.time.OffsetDateTime;
import java.util.UUID;

public record StatementExportRequestedEvent(
        UUID exportId,
        UUID userId,
        String format,
        OffsetDateTime occurredAt) {
}
