package com.boot41.cardplatform.dto.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Transaction initiation request")
public record InitiateTransactionRequest(
        @NotNull @Schema(example = "9a218596-8a10-45bc-8a4f-c5a8a726a6fd") UUID cardId,
        @NotNull @DecimalMin(value = "0.01", message = "amount must be greater than zero") @Schema(example = "125.50") BigDecimal amount,
        @NotNull @Pattern(regexp = "^[A-Z]{3}$", message = "currency must be a 3-letter ISO code") @Schema(example = "USD") String currency,
        @NotNull @Valid MerchantInfoDto merchant,
        @Schema(example = "AUTOMATIC") CaptureMethod captureMethod) {

    public enum CaptureMethod {
        AUTOMATIC,
        MANUAL
    }
}
