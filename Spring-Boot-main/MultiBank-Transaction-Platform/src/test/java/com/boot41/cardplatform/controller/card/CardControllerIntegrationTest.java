package com.boot41.cardplatform.controller.card;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.boot41.cardplatform.dto.card.ListCardsResponse;
import com.boot41.cardplatform.config.SecurityConfig;
import com.boot41.cardplatform.dto.card.LinkCardResponse;
import com.boot41.cardplatform.exception.GlobalExceptionHandler;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.card.CardQueryService;
import com.boot41.cardplatform.service.card.CardLinkingService;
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
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = CardController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, CardControllerIntegrationTest.TestConfig.class})
class CardControllerIntegrationTest {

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
    private CardLinkingService cardLinkingService;

    @MockBean
    private CardQueryService cardQueryService;

    @Test
    void linkCard_authenticatedUser_returnsCreated() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        String requestBody = """
                {
                  "stripePaymentMethodId":"pm_card_visa",
                  "bin":"424242",
                  "setAsDefault":true
                }
                """;

        when(cardLinkingService.linkCard(eq(userId), any(), eq("idem-1"))).thenReturn(
                new LinkCardResponse(cardId, "LINKED", "CHASE_US", "visa", "4242", 12, 2030, "pm_123", "Card linked successfully."));

        UserPrincipal principal = new UserPrincipal(
                userId,
                "jane@example.com",
                "x",
                com.boot41.cardplatform.entity.onboarding.UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                principal.getAuthorities());

        mockMvc.perform(post("/v1/user/cards/link")
                        .with(authentication(auth))
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cardId").value(cardId.toString()))
                .andExpect(jsonPath("$.status").value("LINKED"));
    }

    @Test
    void linkCard_withoutAuth_returnsForbiddenOrUnauthorized() throws Exception {
        String requestBody = """
                {
                  "stripePaymentMethodId":"pm_card_visa",
                  "bin":"424242",
                  "setAsDefault":true
                }
                """;

        mockMvc.perform(post("/v1/user/cards/link")
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void linkCard_invalidBinFormat_returnsBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        UserPrincipal principal = new UserPrincipal(
                userId,
                "jane@example.com",
                "x",
                com.boot41.cardplatform.entity.onboarding.UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                principal.getAuthorities());

        String invalidBody = """
                {
                  "stripePaymentMethodId":"pm_card_visa",
                  "bin":"42",
                  "setAsDefault":true
                }
                """;

        mockMvc.perform(post("/v1/user/cards/link")
                        .with(authentication(auth))
                        .header("Idempotency-Key", "idem-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listCards_authenticatedUser_returnsOk() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();

        UserPrincipal principal = new UserPrincipal(
                userId,
                "jane@example.com",
                "x",
                com.boot41.cardplatform.entity.onboarding.UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                principal.getAuthorities());

        when(cardQueryService.listCards(userId)).thenReturn(new ListCardsResponse(List.of(
                new com.boot41.cardplatform.dto.card.CardSummaryResponse(
                        cardId,
                        "LINKED",
                        "CHASE_US",
                        "visa",
                        "4242",
                        12,
                        2030,
                        true,
                        null,
                        null))));

        mockMvc.perform(get("/v1/user/cards")
                        .with(authentication(auth)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].cardId").value(cardId.toString()))
                .andExpect(jsonPath("$.cards[0].last4").value("4242"))
                .andExpect(jsonPath("$.cards[0].defaultCard").value(true));
    }
}
