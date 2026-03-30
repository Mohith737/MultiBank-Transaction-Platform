package com.boot41.cardplatform.dto.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(description = "Transaction initiation response")
public record InitiateTransactionResponse(
        @Schema(example = "9a218596-8a10-45bc-8a4f-c5a8a726a6fd") UUID transactionId,
        @Schema(example = "AUTHORIZED") String status,
        @Schema(example = "ALLOW") String fraudDecision,
        RoutingInfo routing,
        @Schema(example = "pi_3QwErTy") String stripePaymentIntentId,
        @Schema(example = "pi_3QwErTy_secret_123") String clientSecret,
        @Schema(example = "amount_over_hard_limit") String reason) {

    @Schema(description = "Bank routing details")
    public record RoutingInfo(
            @Schema(example = "CHASE_US") String bankPartnerCode,
            @Schema(example = "linked_card_partner_active") String reason) {
    }
}
