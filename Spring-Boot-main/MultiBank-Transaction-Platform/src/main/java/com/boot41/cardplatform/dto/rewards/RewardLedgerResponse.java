package com.boot41.cardplatform.dto.rewards;

import java.util.List;

public record RewardLedgerResponse(
        List<RewardLedgerItemResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext) {
}
