package com.boot41.cardplatform.dto.rewards;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record RedeemRewardsRequest(
        @Min(value = 1, message = "points must be greater than 0")
        @Schema(example = "200")
        int points,
        @NotBlank(message = "checkoutReference is required")
        @Schema(example = "order-8f3a1")
        String checkoutReference,
        @Schema(example = "Apply points on checkout")
        String description) {
}
