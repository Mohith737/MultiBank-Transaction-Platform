package com.boot41.cardplatform.dto.limits;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Effective user spending limits and current usage")
public record SpendingLimitResponse(
        UUID userId,
        @Schema(example = "USD") String currency,
        @Schema(example = "5000.00") BigDecimal perTransactionLimit,
        @Schema(example = "12000.00") BigDecimal dailyLimit,
        @Schema(example = "100000.00") BigDecimal monthlyLimit,
        @Schema(example = "true") boolean enabled,
        OffsetDateTime updatedAt,
        Usage usage) {

    public record Usage(
            @Schema(example = "2200.00") BigDecimal dailySpent,
            @Schema(example = "7400.00") BigDecimal monthlySpent) {
    }
}
