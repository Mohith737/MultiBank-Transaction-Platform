package com.boot41.cardplatform.dto.dispute;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Schema(description = "Dispute details with status timeline")
public record DisputeDetailsResponse(
        UUID disputeId,
        UUID transactionId,
        String stripeDisputeId,
        String status,
        String reason,
        BigDecimal amount,
        String currency,
        List<TimelineItem> timeline) {

    public record TimelineItem(
            String status,
            OffsetDateTime at,
            String source,
            String note) {
    }
}
