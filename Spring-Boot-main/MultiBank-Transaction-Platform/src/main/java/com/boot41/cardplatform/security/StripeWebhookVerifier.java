package com.boot41.cardplatform.security;

import com.boot41.cardplatform.exception.UnauthorizedWebhookException;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StripeWebhookVerifier {

    private final String webhookSecret;

    public StripeWebhookVerifier(@Value("${app.stripe.webhook-secret:}") String webhookSecret) {
        this.webhookSecret = webhookSecret;
    }

    public Event verifyAndConstruct(String payload, String stripeSignature) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new UnauthorizedWebhookException("Stripe webhook secret is not configured");
        }
        if (stripeSignature == null || stripeSignature.isBlank()) {
            throw new UnauthorizedWebhookException("Missing Stripe-Signature header");
        }
        try {
            return Webhook.constructEvent(payload, stripeSignature, webhookSecret);
        } catch (Exception ex) {
            throw new UnauthorizedWebhookException("Invalid Stripe webhook signature");
        }
    }
}
