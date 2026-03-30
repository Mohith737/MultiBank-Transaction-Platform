package com.boot41.cardplatform.dto.card;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "List of linked cards for authenticated user")
public record ListCardsResponse(List<CardSummaryResponse> cards) {
}
