package com.boot41.cardplatform.controller.limits;

import com.boot41.cardplatform.dto.limits.SpendingLimitResponse;
import com.boot41.cardplatform.dto.limits.UpsertSpendingLimitRequest;
import com.boot41.cardplatform.exception.ApiErrorResponse;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.limits.SpendingLimitService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/user/limits")
@RequiredArgsConstructor
@Tag(name = "Limits", description = "User spending limits")
@SecurityRequirement(name = "bearerAuth")
public class SpendingLimitController {

    private final SpendingLimitService spendingLimitService;

    @Operation(summary = "Create or update spending limits", description = "Upserts authenticated user's spending limits")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Limits updated", content = @Content(schema = @Schema(implementation = SpendingLimitResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validation or bad request"),
            @ApiResponse(responseCode = "401", description = "Unauthorized", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PutMapping("/spending")
    public ResponseEntity<SpendingLimitResponse> upsertSpendingLimit(
            @Valid @RequestBody UpsertSpendingLimitRequest request,
            @Parameter(description = "Idempotency key for safe retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        SpendingLimitResponse response = spendingLimitService.upsertSpendingLimit(principal.getId(), request, idempotencyKey);
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Get effective spending limits", description = "Returns effective authenticated user's spending limits and usage for requested currency")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Limits fetched", content = @Content(schema = @Schema(implementation = SpendingLimitResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid or missing currency"),
            @ApiResponse(responseCode = "401", description = "Unauthorized", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @GetMapping("/spending")
    public ResponseEntity<SpendingLimitResponse> getSpendingLimit(
            @Parameter(description = "3-letter ISO currency code (e.g., USD)", required = true)
            @RequestParam String currency,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(spendingLimitService.getSpendingLimit(principal.getId(), currency));
    }
}
