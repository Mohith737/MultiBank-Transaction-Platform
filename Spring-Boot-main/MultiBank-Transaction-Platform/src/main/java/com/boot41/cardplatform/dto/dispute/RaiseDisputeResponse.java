package com.boot41.cardplatform.dto.dispute;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Raised dispute response")
public record RaiseDisputeResponse(
        UUID disputeId,
        UUID transactionId,
        String stripeDisputeId,
        String status,
        String reason,
        BigDecimal amount,
        String currency,
        OffsetDateTime createdAt) {
}
