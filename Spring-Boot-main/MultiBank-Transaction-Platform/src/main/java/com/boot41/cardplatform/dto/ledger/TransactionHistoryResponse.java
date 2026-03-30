package com.boot41.cardplatform.dto.ledger;

import java.util.List;

public record TransactionHistoryResponse(
        List<TransactionHistoryItemResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        Enrichment enrichment) {

    public record Enrichment(
            boolean requested,
            boolean partialFailure) {
    }
}
