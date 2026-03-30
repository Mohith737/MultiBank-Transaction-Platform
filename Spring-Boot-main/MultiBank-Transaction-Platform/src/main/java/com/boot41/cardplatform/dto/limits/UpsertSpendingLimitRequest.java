package com.boot41.cardplatform.dto.limits;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;

@Schema(description = "Create or update user spending limits")
public record UpsertSpendingLimitRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Z]{3}$", message = "currency must be a 3-letter ISO code")
        @Schema(example = "USD")
        String currency,

        @NotNull
        @DecimalMin(value = "0.00", inclusive = true, message = "perTransactionLimit must be >= 0")
        @Schema(example = "5000.00")
        BigDecimal perTransactionLimit,

        @NotNull
        @DecimalMin(value = "0.00", inclusive = true, message = "dailyLimit must be >= 0")
        @Schema(example = "12000.00")
        BigDecimal dailyLimit,

        @NotNull
        @DecimalMin(value = "0.00", inclusive = true, message = "monthlyLimit must be >= 0")
        @Schema(example = "100000.00")
        BigDecimal monthlyLimit,

        @Schema(example = "true")
        Boolean enabled) {
}
