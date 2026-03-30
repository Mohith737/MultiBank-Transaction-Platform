package com.boot41.cardplatform.dto.onboarding;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Generic webhook acceptance response")
public record AcceptResponse(
        @Schema(example = "true") boolean accepted) {
}
