package com.boot41.cardplatform.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "JWT token pair response")
public record TokenResponse(
        @Schema(example = "Bearer") String tokenType,
        @Schema(example = "eyJhbGciOi...") String accessToken,
        @Schema(example = "900") long expiresInSeconds,
        @Schema(example = "c1f4c6c3-...") String refreshToken) {
}
