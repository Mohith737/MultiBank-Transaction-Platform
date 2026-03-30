package com.boot41.cardplatform.controller.limits;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.boot41.cardplatform.config.SecurityConfig;
import com.boot41.cardplatform.dto.limits.SpendingLimitResponse;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.exception.GlobalExceptionHandler;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.limits.SpendingLimitService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SpendingLimitController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, SpendingLimitControllerIntegrationTest.TestConfig.class})
class SpendingLimitControllerIntegrationTest {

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
    private SpendingLimitService spendingLimitService;

    @Test
    void upsertSpendingLimit_authenticated_returns200() throws Exception {
        UUID userId = UUID.randomUUID();

        SpendingLimitResponse response = new SpendingLimitResponse(
                userId,
                "USD",
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(12000),
                BigDecimal.valueOf(100000),
                true,
                OffsetDateTime.now(),
                new SpendingLimitResponse.Usage(BigDecimal.valueOf(100), BigDecimal.valueOf(1000)));

        when(spendingLimitService.upsertSpendingLimit(eq(userId), any(), eq("idem-limit-1"))).thenReturn(response);

        mockMvc.perform(put("/v1/user/limits/spending")
                        .with(authentication(userAuth(userId)))
                        .header("Idempotency-Key", "idem-limit-1")
                        .contentType("application/json")
                        .content("""
                                {
                                  "currency":"USD",
                                  "perTransactionLimit":5000.00,
                                  "dailyLimit":12000.00,
                                  "monthlyLimit":100000.00,
                                  "enabled":true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("USD"));
    }

    @Test
    void getSpendingLimit_authenticated_returns200() throws Exception {
        UUID userId = UUID.randomUUID();
        when(spendingLimitService.getSpendingLimit(userId, "USD")).thenReturn(new SpendingLimitResponse(
                userId,
                "USD",
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(12000),
                BigDecimal.valueOf(100000),
                true,
                OffsetDateTime.now(),
                new SpendingLimitResponse.Usage(BigDecimal.ZERO, BigDecimal.ZERO)));

        mockMvc.perform(get("/v1/user/limits/spending")
                        .param("currency", "USD")
                        .with(authentication(userAuth(userId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyLimit").value(12000));
    }

    @Test
    void getSpendingLimit_missingCurrency_returnsBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        mockMvc.perform(get("/v1/user/limits/spending")
                        .with(authentication(userAuth(userId))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void upsertSpendingLimit_missingAuth_returns4xx() throws Exception {
        mockMvc.perform(put("/v1/user/limits/spending")
                        .header("Idempotency-Key", "idem-limit-2")
                        .contentType("application/json")
                        .content("""
                                {
                                  "currency":"USD",
                                  "perTransactionLimit":5000.00,
                                  "dailyLimit":12000.00,
                                  "monthlyLimit":100000.00,
                                  "enabled":true
                                }
                                """))
                .andExpect(status().is4xxClientError());
    }

    private UsernamePasswordAuthenticationToken userAuth(UUID userId) {
        UserPrincipal principal = new UserPrincipal(
                userId,
                "jane@example.com",
                "x",
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        return new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
    }
}
