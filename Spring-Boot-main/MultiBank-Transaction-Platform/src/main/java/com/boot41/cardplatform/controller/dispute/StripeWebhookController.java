package com.boot41.cardplatform.controller.dispute;

import com.boot41.cardplatform.dto.dispute.StripeWebhookAcceptResponse;
import com.boot41.cardplatform.exception.ApiErrorResponse;
import com.boot41.cardplatform.service.webhook.StripeWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/webhooks")
@RequiredArgsConstructor
@Tag(name = "Stripe Webhooks", description = "Stripe webhook callbacks for dispute and rewards lifecycle")
public class StripeWebhookController {

    private final StripeWebhookService stripeWebhookService;

    @Operation(summary = "Stripe webhook", description = "Receives signed Stripe events and updates dispute lifecycle")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook accepted", content = @Content(schema = @Schema(implementation = StripeWebhookAcceptResponse.class))),
            @ApiResponse(responseCode = "401", description = "Invalid webhook signature", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Webhook idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/stripe")
    public ResponseEntity<StripeWebhookAcceptResponse> handleStripeWebhook(
            @Parameter(description = "Stripe signature header", required = true)
            @RequestHeader("Stripe-Signature") String signature,
            @RequestBody String rawPayload) {
        return ResponseEntity.ok(stripeWebhookService.handle(signature, rawPayload));
    }
}
