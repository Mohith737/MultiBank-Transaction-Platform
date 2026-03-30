package com.boot41.cardplatform.controller.transaction;

import com.boot41.cardplatform.dto.transaction.InitiateTransactionRequest;
import com.boot41.cardplatform.dto.transaction.InitiateTransactionResponse;
import com.boot41.cardplatform.exception.ApiErrorResponse;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.transaction.TransactionInitiationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/user/transactions")
@RequiredArgsConstructor
@Tag(name = "Transactions", description = "Transaction initiation, fraud screening, and bank routing")
@SecurityRequirement(name = "bearerAuth")
public class TransactionController {

    private final TransactionInitiationService transactionInitiationService;

    @Operation(summary = "Initiate transaction", description = "Runs fraud screening, selects bank route, and creates Stripe PaymentIntent for authorization")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Authorization processed", content = @Content(schema = @Schema(implementation = InitiateTransactionResponse.class))),
            @ApiResponse(responseCode = "202", description = "Flagged for review", content = @Content(schema = @Schema(implementation = InitiateTransactionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validation or bad request"),
            @ApiResponse(responseCode = "401", description = "Unauthorized", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "User/card not found", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "Fraud blocked, spending limit breached, or routing not possible", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Stripe upstream failure", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/initiate")
    public ResponseEntity<InitiateTransactionResponse> initiateTransaction(
            @Valid @RequestBody InitiateTransactionRequest request,
            @Parameter(description = "Idempotency key for safe retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        TransactionInitiationService.TransactionInitiationResult result = transactionInitiationService
                .initiateTransaction(principal.getId(), request, idempotencyKey);
        return ResponseEntity.status(result.httpStatus()).body(result.response());
    }
}
