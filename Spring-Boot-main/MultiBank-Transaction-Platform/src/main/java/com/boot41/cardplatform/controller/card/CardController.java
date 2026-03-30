package com.boot41.cardplatform.controller.card;

import com.boot41.cardplatform.dto.card.ListCardsResponse;
import com.boot41.cardplatform.dto.card.LinkCardRequest;
import com.boot41.cardplatform.dto.card.LinkCardResponse;
import com.boot41.cardplatform.exception.ApiErrorResponse;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.card.CardQueryService;
import com.boot41.cardplatform.service.card.CardLinkingService;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/user/cards")
@RequiredArgsConstructor
@Tag(name = "Cards", description = "Card linking APIs")
@SecurityRequirement(name = "bearerAuth")
public class CardController {

    private final CardLinkingService cardLinkingService;
    private final CardQueryService cardQueryService;

    @Operation(summary = "List user cards", description = "Returns authenticated user's cards with safe masked metadata only")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cards fetched", content = @Content(schema = @Schema(implementation = ListCardsResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @GetMapping
    public ResponseEntity<ListCardsResponse> listCards(Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(cardQueryService.listCards(principal.getId()));
    }

    @Operation(summary = "Link card", description = "Links Stripe payment method to authenticated user after BIN/bank validation")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Card linked", content = @Content(schema = @Schema(implementation = LinkCardResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validation or bad request"),
            @ApiResponse(responseCode = "401", description = "Unauthorized", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "User not eligible", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "User or Stripe customer missing", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "BIN not supported", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Stripe upstream failure", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/link")
    public ResponseEntity<LinkCardResponse> linkCard(
            @Valid @RequestBody LinkCardRequest request,
            @Parameter(description = "Idempotency key for safe retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        LinkCardResponse response = cardLinkingService.linkCard(principal.getId(), request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
