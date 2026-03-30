package com.boot41.cardplatform.controller.dispute;

import com.boot41.cardplatform.dto.dispute.DisputeDetailsResponse;
import com.boot41.cardplatform.dto.dispute.RaiseDisputeRequest;
import com.boot41.cardplatform.dto.dispute.RaiseDisputeResponse;
import com.boot41.cardplatform.dto.dispute.SubmitDisputeEvidenceResponse;
import com.boot41.cardplatform.dto.dispute.UpsertDisputeEvidenceRequest;
import com.boot41.cardplatform.dto.dispute.UpsertDisputeEvidenceResponse;
import com.boot41.cardplatform.exception.ApiErrorResponse;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.dispute.DisputeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/user/disputes")
@RequiredArgsConstructor
@Tag(name = "Disputes", description = "Dispute raise, evidence submission, and status tracking")
@SecurityRequirement(name = "bearerAuth")
public class DisputeController {

    private final DisputeService disputeService;

    @Operation(summary = "Raise dispute", description = "Creates dispute for an eligible transaction")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Dispute created", content = @Content(schema = @Schema(implementation = RaiseDisputeResponse.class))),
            @ApiResponse(responseCode = "404", description = "Transaction not found", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Duplicate active dispute or idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "Eligibility validation failed", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping
    public ResponseEntity<RaiseDisputeResponse> raiseDispute(
            @Valid @RequestBody RaiseDisputeRequest request,
            @Parameter(description = "Idempotency key for safe retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        RaiseDisputeResponse response = disputeService.raiseDispute(principal.getId(), request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "Upsert evidence draft", description = "Creates or updates dispute evidence draft")
    @PutMapping("/{disputeId}/evidence")
    public ResponseEntity<UpsertDisputeEvidenceResponse> upsertEvidence(
            @PathVariable UUID disputeId,
            @Valid @RequestBody UpsertDisputeEvidenceRequest request,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(disputeService.upsertEvidence(principal.getId(), disputeId, request));
    }

    @Operation(summary = "Submit evidence", description = "Submits drafted evidence to Stripe Dispute API")
    @PostMapping("/{disputeId}/submit")
    public ResponseEntity<SubmitDisputeEvidenceResponse> submitEvidence(
            @PathVariable UUID disputeId,
            @Parameter(description = "Idempotency key for safe retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        SubmitDisputeEvidenceResponse response = disputeService.submitEvidence(principal.getId(), disputeId, idempotencyKey);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @Operation(summary = "Get dispute status", description = "Returns dispute details with timeline")
    @GetMapping("/{disputeId}")
    public ResponseEntity<DisputeDetailsResponse> getDispute(
            @PathVariable UUID disputeId,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(disputeService.getDispute(principal.getId(), disputeId));
    }
}
