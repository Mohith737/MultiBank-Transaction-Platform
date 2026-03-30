package com.boot41.cardplatform.dto.card;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(description = "Card linking request")
public record LinkCardRequest(
        @NotBlank @Pattern(regexp = "^pm_[A-Za-z0-9_]+$", message = "stripePaymentMethodId must be a valid Stripe payment method id") @Schema(example = "pm_1Q2w3e4r5t") String stripePaymentMethodId,
        @NotBlank @Pattern(regexp = "^[0-9]{6,8}$", message = "BIN must contain 6-8 digits") @Schema(example = "424242") String bin,
        @Schema(example = "true") boolean setAsDefault) {
}
