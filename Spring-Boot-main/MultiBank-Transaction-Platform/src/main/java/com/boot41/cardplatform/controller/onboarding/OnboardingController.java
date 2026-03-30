package com.boot41.cardplatform.controller.onboarding;

import com.boot41.cardplatform.dto.onboarding.AcceptResponse;
import com.boot41.cardplatform.dto.onboarding.KycCallbackRequest;
import com.boot41.cardplatform.dto.onboarding.RegisterUserRequest;
import com.boot41.cardplatform.dto.onboarding.RegisterUserResponse;
import com.boot41.cardplatform.exception.ApiErrorResponse;
import com.boot41.cardplatform.service.onboarding.KycCallbackService;
import com.boot41.cardplatform.service.onboarding.RegistrationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1")
@RequiredArgsConstructor
@Tag(name = "Onboarding", description = "User registration and KYC callback APIs")
public class OnboardingController {

    private final RegistrationService registrationService;
    private final KycCallbackService kycCallbackService;
    private final ObjectMapper objectMapper;

    @Operation(summary = "Register user", description = "Creates user in PENDING_KYC and triggers async mocked KYC flow")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Registration accepted", content = @Content(schema = @Schema(implementation = RegisterUserResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validation failed"),
            @ApiResponse(responseCode = "409", description = "Duplicate or idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Stripe upstream failure", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/users/register")
    public ResponseEntity<RegisterUserResponse> registerUser(
            @Valid @RequestBody RegisterUserRequest request,
            @Parameter(description = "Idempotency key for safe retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        RegisterUserResponse response = registrationService.registerUser(request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @Operation(summary = "KYC callback", description = "Receives signed KYC provider callback and updates KYC/user status")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Callback accepted", content = @Content(schema = @Schema(implementation = AcceptResponse.class))),
            @ApiResponse(responseCode = "401", description = "Invalid webhook signature", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "User or KYC case not found", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Webhook idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/kyc/callback")
    public ResponseEntity<AcceptResponse> handleKycCallback(
            @Parameter(description = "HMAC SHA-256 signature of raw payload", required = true)
            @RequestHeader("X-KYC-Signature") String signature,
            @Parameter(description = "Unique webhook event id", required = true)
            @RequestHeader("X-Event-Id") String eventId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    description = "Raw KYC callback payload",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = KycCallbackRequest.class),
                            examples = @ExampleObject(value = "{\"providerRefId\":\"mock_kyc_123\",\"userExternalId\":\"9a218596-8a10-45bc-8a4f-c5a8a726a6fd\",\"status\":\"APPROVED\",\"riskScore\":12,\"reason\":null,\"eventTime\":\"2026-03-01T10:12:43Z\"}")))
            @RequestBody String rawPayload) {
        KycCallbackRequest request = parseKycCallback(rawPayload);
        AcceptResponse response = kycCallbackService.handleExternalCallback(request, eventId, signature, rawPayload);
        return ResponseEntity.ok(response);
    }

    private KycCallbackRequest parseKycCallback(String rawPayload) {
        try {
            KycCallbackRequest request = objectMapper.readValue(rawPayload, KycCallbackRequest.class);
            if (request.providerRefId() == null || request.providerRefId().isBlank()) {
                throw new IllegalArgumentException("providerRefId is required");
            }
            if (request.userExternalId() == null || request.status() == null || request.eventTime() == null) {
                throw new IllegalArgumentException("userExternalId, status and eventTime are required");
            }
            return request;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid callback payload", ex);
        }
    }
}
