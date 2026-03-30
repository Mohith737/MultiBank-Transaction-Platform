package com.boot41.cardplatform.dto.ledger;

import com.boot41.cardplatform.entity.ledger.StatementExportFormat;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record CreateStatementExportRequest(
        @NotNull StatementExportFormat format,
        @NotNull @Valid Filters filters,
        Boolean includeStripeMetadata) {

    public record Filters(
            OffsetDateTime fromDate,
            OffsetDateTime toDate,
            List<TransactionStatus> status,
            BigDecimal minAmount,
            BigDecimal maxAmount,
            String currency,
            UUID cardId,
            String q) {
    }
}
