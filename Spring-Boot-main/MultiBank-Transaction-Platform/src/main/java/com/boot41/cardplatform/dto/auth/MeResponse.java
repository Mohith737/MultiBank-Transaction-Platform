package com.boot41.cardplatform.dto.auth;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(description = "Authenticated user profile")
public record MeResponse(
        @Schema(example = "9a218596-8a10-45bc-8a4f-c5a8a726a6fd") UUID userId,
        @Schema(example = "jane@example.com") String email,
        @Schema(example = "ACTIVE") String status,
        @ArraySchema(schema = @Schema(example = "ROLE_USER")) List<String> roles) {
}
