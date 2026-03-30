package com.boot41.cardplatform.dto.ledger;

import java.time.OffsetDateTime;
import java.util.UUID;

public record StatementExportStatusResponse(
        UUID exportId,
        String status,
        String format,
        String fileName,
        String downloadPath,
        String downloadToken,
        OffsetDateTime expiresAt,
        String failureReason) {
}
