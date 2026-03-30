package com.boot41.cardplatform.dto.card;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Safe card summary for authenticated user")
public record CardSummaryResponse(
        @Schema(example = "9a218596-8a10-45bc-8a4f-c5a8a726a6fd") UUID cardId,
        @Schema(example = "LINKED") String status,
        @Schema(example = "CHASE_US") String bankPartnerCode,
        @Schema(example = "visa") String cardBrand,
        @Schema(example = "4242") String last4,
        @Schema(example = "12") Integer expMonth,
        @Schema(example = "2030") Integer expYear,
        @Schema(example = "true") boolean defaultCard,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
