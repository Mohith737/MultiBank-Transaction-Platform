package com.boot41.cardplatform.dto.dispute;

import com.boot41.cardplatform.entity.dispute.DisputeReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Raise dispute request")
public record RaiseDisputeRequest(
        @NotNull @Schema(example = "9a218596-8a10-45bc-8a4f-c5a8a726a6fd") UUID transactionId,
        @NotNull @Schema(example = "FRAUDULENT") DisputeReason reason,
        @NotNull @DecimalMin(value = "0.01", message = "amount must be greater than zero") @Schema(example = "120.50") BigDecimal amount,
        @NotNull @Pattern(regexp = "^[A-Z]{3}$", message = "currency must be a 3-letter ISO code") @Schema(example = "USD") String currency,
        @Schema(example = "Cardholder does not recognize this charge") String description) {
}
