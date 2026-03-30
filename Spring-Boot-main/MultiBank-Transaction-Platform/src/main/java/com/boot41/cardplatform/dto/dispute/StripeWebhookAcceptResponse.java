package com.boot41.cardplatform.dto.dispute;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Stripe webhook acceptance response")
public record StripeWebhookAcceptResponse(boolean accepted) {
}
