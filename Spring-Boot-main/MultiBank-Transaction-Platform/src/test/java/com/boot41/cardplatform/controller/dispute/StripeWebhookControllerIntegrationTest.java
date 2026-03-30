package com.boot41.cardplatform.controller.dispute;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.boot41.cardplatform.config.SecurityConfig;
import com.boot41.cardplatform.dto.dispute.StripeWebhookAcceptResponse;
import com.boot41.cardplatform.exception.GlobalExceptionHandler;
import com.boot41.cardplatform.exception.UnauthorizedWebhookException;
import com.boot41.cardplatform.service.webhook.StripeWebhookService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = StripeWebhookController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class StripeWebhookControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private StripeWebhookService stripeWebhookService;

    @Test
    void handleStripeWebhook_validPayload_returnsOk() throws Exception {
        String body = "{\"id\":\"evt_1\",\"type\":\"charge.dispute.updated\"}";
        when(stripeWebhookService.handle(eq("sig"), eq(body)))
                .thenReturn(new StripeWebhookAcceptResponse(true));

        mockMvc.perform(post("/v1/webhooks/stripe")
                        .header("Stripe-Signature", "sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true));
    }

    @Test
    void handleStripeWebhook_invalidSignature_returnsUnauthorized() throws Exception {
        String body = "{\"id\":\"evt_2\",\"type\":\"charge.dispute.updated\"}";
        when(stripeWebhookService.handle(eq("bad"), eq(body)))
                .thenThrow(new UnauthorizedWebhookException("Invalid Stripe webhook signature"));

        mockMvc.perform(post("/v1/webhooks/stripe")
                        .header("Stripe-Signature", "bad")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid Stripe webhook signature"));
    }
}
