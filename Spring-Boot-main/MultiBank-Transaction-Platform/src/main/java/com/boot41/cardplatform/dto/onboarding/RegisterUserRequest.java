package com.boot41.cardplatform.dto.onboarding;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

@Schema(description = "User registration request")
public record RegisterUserRequest(
        @NotBlank @Size(max = 100) @Schema(example = "Jane Doe") String fullName,
        @NotBlank @Email @Size(max = 120) @Schema(example = "jane@example.com") String email,
        @NotBlank @Pattern(regexp = "^\\+?[0-9]{10,15}$", message = "Phone must contain 10-15 digits") @Schema(example = "+15551234567") String phone,
        @NotBlank @Size(min = 8, max = 128) @Schema(example = "StrongPass#123") String password,
        @NotNull @Schema(example = "1996-08-11") LocalDate dateOfBirth,
        @NotBlank @Pattern(regexp = "^[A-Z]{2}$", message = "Country code must be 2 uppercase letters") @Schema(example = "US") String countryCode,
        @Valid Address address) {

    @Schema(description = "Postal address")
    public record Address(
            @NotBlank @Size(max = 120) @Schema(example = "221B Baker Street") String line1,
            @NotBlank @Size(max = 80) @Schema(example = "New York") String city,
            @NotBlank @Size(max = 80) @Schema(example = "NY") String state,
            @NotBlank @Size(max = 20) @Schema(example = "10001") String postalCode) {
    }
}
