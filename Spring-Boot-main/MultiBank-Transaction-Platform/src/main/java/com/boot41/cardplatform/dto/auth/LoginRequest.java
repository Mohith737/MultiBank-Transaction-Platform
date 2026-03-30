package com.boot41.cardplatform.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Login request")
public record LoginRequest(
        @NotBlank @Email @Schema(example = "jane@example.com") String email,
        @NotBlank @Schema(example = "StrongPass#123") String password) {
}
