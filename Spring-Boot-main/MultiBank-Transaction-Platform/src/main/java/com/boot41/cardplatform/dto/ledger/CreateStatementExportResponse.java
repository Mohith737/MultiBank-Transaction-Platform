package com.boot41.cardplatform.dto.ledger;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CreateStatementExportResponse(
        UUID exportId,
        String status,
        OffsetDateTime requestedAt) {
}
