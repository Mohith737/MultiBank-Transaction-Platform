package com.boot41.cardplatform.dto.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Merchant metadata")
public record MerchantInfoDto(
        @NotBlank @Size(max = 160) @Schema(example = "Acme Store") String name,
        @NotBlank @Pattern(regexp = "^[0-9]{4}$", message = "merchant.mcc must contain 4 digits") @Schema(example = "5411") String mcc,
        @NotBlank @Pattern(regexp = "^[A-Z]{2}$", message = "merchant.countryCode must be an ISO alpha-2 code") @Schema(example = "US") String countryCode) {
}
