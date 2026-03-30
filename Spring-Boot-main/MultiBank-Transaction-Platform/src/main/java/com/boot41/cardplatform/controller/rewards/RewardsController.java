package com.boot41.cardplatform.controller.rewards;

import com.boot41.cardplatform.dto.rewards.RedeemRewardsRequest;
import com.boot41.cardplatform.dto.rewards.RedeemRewardsResponse;
import com.boot41.cardplatform.dto.rewards.RewardBalanceResponse;
import com.boot41.cardplatform.dto.rewards.RewardLedgerResponse;
import com.boot41.cardplatform.exception.ApiErrorResponse;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.rewards.RewardQueryService;
import com.boot41.cardplatform.service.rewards.RewardRedemptionService;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/user/rewards")
@RequiredArgsConstructor
@Tag(name = "Rewards", description = "Reward balance, ledger, and redemption checkout")
@SecurityRequirement(name = "bearerAuth")
public class RewardsController {

    private final RewardQueryService rewardQueryService;
    private final RewardRedemptionService rewardRedemptionService;

    @Operation(summary = "Get reward balance")
    @GetMapping("/balance")
    public ResponseEntity<RewardBalanceResponse> balance(Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(rewardQueryService.getBalance(principal.getId()));
    }

    @Operation(summary = "Get reward ledger")
    @GetMapping("/ledger")
    public ResponseEntity<RewardLedgerResponse> ledger(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(rewardQueryService.getLedger(principal.getId(), page, size));
    }

    @Operation(summary = "Redeem reward points")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Redemption completed", content = @Content(schema = @Schema(implementation = RedeemRewardsResponse.class))),
            @ApiResponse(responseCode = "409", description = "Insufficient points or idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/redeem")
    public ResponseEntity<RedeemRewardsResponse> redeem(
            @Valid @RequestBody RedeemRewardsRequest request,
            @Parameter(description = "Idempotency key for safe retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        RedeemRewardsResponse response = rewardRedemptionService.redeem(principal.getId(), request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }
}
