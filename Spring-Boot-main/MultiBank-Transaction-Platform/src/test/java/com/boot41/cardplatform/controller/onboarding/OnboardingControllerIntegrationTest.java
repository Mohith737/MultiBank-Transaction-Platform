package com.boot41.cardplatform.controller.onboarding;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.boot41.cardplatform.config.SecurityConfig;
import com.boot41.cardplatform.dto.onboarding.AcceptResponse;
import com.boot41.cardplatform.dto.onboarding.KycCallbackRequest;
import com.boot41.cardplatform.dto.onboarding.RegisterUserRequest;
import com.boot41.cardplatform.dto.onboarding.RegisterUserResponse;
import com.boot41.cardplatform.entity.onboarding.KycStatus;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.exception.GlobalExceptionHandler;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.exception.UnauthorizedWebhookException;
import com.boot41.cardplatform.service.onboarding.KycCallbackService;
import com.boot41.cardplatform.service.onboarding.RegistrationService;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;

@WebMvcTest(controllers = OnboardingController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, OnboardingControllerIntegrationTest.TestConfig.class})
class OnboardingControllerIntegrationTest {

    @TestConfiguration
    static class TestConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().findAndRegisterModules();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private RegistrationService registrationService;

    @MockBean
    private KycCallbackService kycCallbackService;

    @Test
    void registerUser_happyPath_returnsAccepted() throws Exception {
        UUID userId = UUID.randomUUID();
        RegisterUserResponse response = new RegisterUserResponse(
                userId,
                UserStatus.PENDING_KYC,
                KycStatus.PENDING,
                "cus_test_123",
                "Registration accepted. KYC verification in progress.");

        RegisterUserRequest request = new RegisterUserRequest(
                "Jane Doe",
                "jane@example.com",
                "+15551234567",
                "StrongPass#123",
                LocalDate.of(1996, 8, 11),
                "US",
                new RegisterUserRequest.Address("221B Baker Street", "New York", "NY", "10001"));

        when(registrationService.registerUser(any(RegisterUserRequest.class), eq("idem-1"))).thenReturn(response);

        mockMvc.perform(post("/v1/users/register")
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING_KYC"))
                .andExpect(jsonPath("$.kycStatus").value("PENDING"))
                .andExpect(jsonPath("$.stripeCustomerId").value("cus_test_123"));
    }

    @Test
    void handleKycCallback_happyPath_returnsOk() throws Exception {
        String body = """
                {
                  "providerRefId": "mock_kyc_11111111-1111-1111-1111-111111111111",
                  "userExternalId": "11111111-1111-1111-1111-111111111111",
                  "status": "APPROVED",
                  "riskScore": 10,
                  "reason": null,
                  "eventTime": "2026-03-02T12:00:00Z"
                }
                """;

        when(kycCallbackService.handleExternalCallback(any(KycCallbackRequest.class), eq("evt-1"), eq("sig"), eq(body)))
                .thenReturn(new AcceptResponse(true));

        mockMvc.perform(post("/v1/kyc/callback")
                        .header("X-KYC-Signature", "sig")
                        .header("X-Event-Id", "evt-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true));
    }

    @Test
    void handleKycCallback_invalidSignature_returnsUnauthorized() throws Exception {
        String body = """
                {
                  "providerRefId": "mock_kyc_22222222-2222-2222-2222-222222222222",
                  "userExternalId": "22222222-2222-2222-2222-222222222222",
                  "status": "APPROVED",
                  "riskScore": 12,
                  "reason": null,
                  "eventTime": "2026-03-02T12:00:00Z"
                }
                """;

        when(kycCallbackService.handleExternalCallback(any(KycCallbackRequest.class), eq("evt-2"), eq("bad"), eq(body)))
                .thenThrow(new UnauthorizedWebhookException("Invalid webhook signature"));

        mockMvc.perform(post("/v1/kyc/callback")
                        .header("X-KYC-Signature", "bad")
                        .header("X-Event-Id", "evt-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid webhook signature"));
    }

    @Test
    void handleKycCallback_mismatchedUserAndCase_returnsNotFound() throws Exception {
        String body = """
                {
                  "providerRefId": "mock_kyc_33333333-3333-3333-3333-333333333333",
                  "userExternalId": "33333333-3333-3333-3333-333333333333",
                  "status": "APPROVED",
                  "riskScore": 7,
                  "reason": null,
                  "eventTime": "2026-03-02T12:00:00Z"
                }
                """;

        when(kycCallbackService.handleExternalCallback(any(KycCallbackRequest.class), eq("evt-3"), eq("sig"), eq(body)))
                .thenThrow(new ResourceNotFoundException("KYC case not found for callback"));

        mockMvc.perform(post("/v1/kyc/callback")
                        .header("X-KYC-Signature", "sig")
                        .header("X-Event-Id", "evt-3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("KYC case not found for callback"));
    }
}
