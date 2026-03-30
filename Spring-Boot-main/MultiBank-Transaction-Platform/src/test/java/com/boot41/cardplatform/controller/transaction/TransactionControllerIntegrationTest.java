package com.boot41.cardplatform.controller.transaction;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.boot41.cardplatform.config.SecurityConfig;
import com.boot41.cardplatform.dto.transaction.InitiateTransactionResponse;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.exception.GlobalExceptionHandler;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.transaction.TransactionInitiationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = TransactionController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, TransactionControllerIntegrationTest.TestConfig.class})
class TransactionControllerIntegrationTest {

    @TestConfiguration
    static class TestConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().findAndRegisterModules();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TransactionInitiationService transactionInitiationService;

    @Test
    void initiateTransaction_authenticatedUser_returnsCreated() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        String requestBody = """
                {
                  "cardId":"%s",
                  "amount":125.50,
                  "currency":"USD",
                  "merchant":{"name":"Acme Store","mcc":"5411","countryCode":"US"},
                  "captureMethod":"AUTOMATIC"
                }
                """.formatted(UUID.randomUUID());

        InitiateTransactionResponse response = new InitiateTransactionResponse(
                txId,
                "AUTHORIZED",
                "ALLOW",
                new InitiateTransactionResponse.RoutingInfo("CHASE_US", "linked_card_partner_active"),
                "pi_123",
                "sec_123",
                null);

        when(transactionInitiationService.initiateTransaction(eq(userId), any(), eq("idem-1")))
                .thenReturn(new TransactionInitiationService.TransactionInitiationResult(HttpStatus.CREATED, response));

        UserPrincipal principal = new UserPrincipal(
                userId,
                "jane@example.com",
                "x",
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                principal.getAuthorities());

        mockMvc.perform(post("/v1/user/transactions/initiate")
                        .with(authentication(auth))
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value(txId.toString()))
                .andExpect(jsonPath("$.status").value("AUTHORIZED"));
    }

    @Test
    void initiateTransaction_missingAuth_returns4xx() throws Exception {
        String requestBody = """
                {
                  "cardId":"%s",
                  "amount":125.50,
                  "currency":"USD",
                  "merchant":{"name":"Acme Store","mcc":"5411","countryCode":"US"}
                }
                """.formatted(UUID.randomUUID());

        mockMvc.perform(post("/v1/user/transactions/initiate")
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void initiateTransaction_invalidPayload_returnsBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        UserPrincipal principal = new UserPrincipal(
                userId,
                "jane@example.com",
                "x",
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                principal.getAuthorities());

        String invalidBody = """
                {
                  "cardId":"%s",
                  "amount":0,
                  "currency":"US",
                  "merchant":{"name":"","mcc":"12","countryCode":"USA"}
                }
                """.formatted(UUID.randomUUID());

        mockMvc.perform(post("/v1/user/transactions/initiate")
                        .with(authentication(auth))
                        .header("Idempotency-Key", "idem-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest());
    }
}
