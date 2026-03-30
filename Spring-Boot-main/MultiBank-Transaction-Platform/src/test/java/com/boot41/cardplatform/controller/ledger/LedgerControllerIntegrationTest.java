package com.boot41.cardplatform.controller.ledger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.boot41.cardplatform.config.SecurityConfig;
import com.boot41.cardplatform.dto.ledger.CreateStatementExportResponse;
import com.boot41.cardplatform.dto.ledger.TransactionHistoryResponse;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.exception.GlobalExceptionHandler;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.ledger.LedgerQueryService;
import com.boot41.cardplatform.service.ledger.StatementExportService;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = LedgerController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, LedgerControllerIntegrationTest.TestConfig.class})
class LedgerControllerIntegrationTest {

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
    private LedgerQueryService ledgerQueryService;

    @MockBean
    private StatementExportService statementExportService;

    @Test
    void getHistory_authenticatedUser_returnsOk() throws Exception {
        UUID userId = UUID.randomUUID();

        when(ledgerQueryService.getHistory(eq(userId), any()))
                .thenReturn(new TransactionHistoryResponse(
                        List.of(),
                        0,
                        20,
                        0,
                        0,
                        false,
                        new TransactionHistoryResponse.Enrichment(false, false)));

        mockMvc.perform(get("/v1/user/transactions/history")
                        .with(authentication(auth(userId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0));
    }

    @Test
    void createExport_authenticatedUser_returnsAccepted() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID exportId = UUID.randomUUID();

        when(statementExportService.createExport(eq(userId), any(), eq("idem-exp-1")))
                .thenReturn(new CreateStatementExportResponse(exportId, "QUEUED", OffsetDateTime.now()));

        String requestBody = """
                {
                  "format":"CSV",
                  "filters":{
                    "currency":"USD"
                  },
                  "includeStripeMetadata":false
                }
                """;

        mockMvc.perform(post("/v1/user/transactions/statements/exports")
                        .with(authentication(auth(userId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "idem-exp-1")
                        .content(requestBody))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.exportId").value(exportId.toString()));
    }

    @Test
    void getHistory_missingAuth_returns4xx() throws Exception {
        mockMvc.perform(get("/v1/user/transactions/history"))
                .andExpect(status().is4xxClientError());
    }

    private UsernamePasswordAuthenticationToken auth(UUID userId) {
        UserPrincipal principal = new UserPrincipal(
                userId,
                "jane@example.com",
                "x",
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        return new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
    }
}
