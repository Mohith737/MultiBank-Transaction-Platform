package com.boot41.cardplatform.controller.ledger;

import com.boot41.cardplatform.dto.ledger.CreateStatementExportRequest;
import com.boot41.cardplatform.dto.ledger.CreateStatementExportResponse;
import com.boot41.cardplatform.dto.ledger.StatementExportStatusResponse;
import com.boot41.cardplatform.dto.ledger.TransactionHistoryRequest;
import com.boot41.cardplatform.dto.ledger.TransactionHistoryResponse;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import com.boot41.cardplatform.exception.ApiErrorResponse;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.ledger.LedgerQueryService;
import com.boot41.cardplatform.service.ledger.StatementExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/user/transactions")
@RequiredArgsConstructor
@Tag(name = "Ledger", description = "Transaction history, filter/search, and statement export")
@SecurityRequirement(name = "bearerAuth")
public class LedgerController {

    private final LedgerQueryService ledgerQueryService;
    private final StatementExportService statementExportService;

    @Operation(summary = "Transaction history", description = "Paginated transaction ledger with optional Stripe metadata enrichment")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ledger fetched", content = @Content(schema = @Schema(implementation = TransactionHistoryResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid filters", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @GetMapping("/history")
    public ResponseEntity<TransactionHistoryResponse> getHistory(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) OffsetDateTime fromDate,
            @RequestParam(required = false) OffsetDateTime toDate,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) java.math.BigDecimal minAmount,
            @RequestParam(required = false) java.math.BigDecimal maxAmount,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) UUID cardId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean includeStripeMetadata,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        TransactionHistoryResponse response = ledgerQueryService.getHistory(
                principal.getId(),
                new TransactionHistoryRequest(
                        page,
                        size,
                        fromDate,
                        toDate,
                        status,
                        minAmount,
                        maxAmount,
                        currency,
                        cardId,
                        q,
                        includeStripeMetadata));
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Request statement export", description = "Creates asynchronous statement export job")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Export queued", content = @Content(schema = @Schema(implementation = CreateStatementExportResponse.class))),
            @ApiResponse(responseCode = "409", description = "Idempotency conflict", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/statements/exports")
    public ResponseEntity<CreateStatementExportResponse> createExport(
            @Valid @RequestBody CreateStatementExportRequest request,
            @Parameter(description = "Idempotency key for safe retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        CreateStatementExportResponse response = statementExportService.createExport(principal.getId(), request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @Operation(summary = "Statement export status", description = "Gets status and download token/path for completed export")
    @GetMapping("/statements/exports/{exportId}")
    public ResponseEntity<StatementExportStatusResponse> getExportStatus(
            @PathVariable UUID exportId,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(statementExportService.getExportStatus(principal.getId(), exportId));
    }

    @Operation(summary = "Download exported statement", description = "Downloads a completed statement using short-lived token")
    @GetMapping("/statements/exports/{exportId}/download")
    public ResponseEntity<ByteArrayResource> downloadExport(
            @PathVariable UUID exportId,
            @RequestParam String token,
            Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        StatementExportService.DownloadedStatement downloaded = statementExportService
                .downloadStatement(principal.getId(), exportId, token);
        ByteArrayResource resource = new ByteArrayResource(downloaded.bytes());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + downloaded.fileName() + "\"")
                .contentLength(downloaded.bytes().length)
                .body(resource);
    }
}
