package com.boot41.cardplatform.service.webhook;

import com.stripe.model.Event;

public interface StripeWebhookEventHandler {
    boolean supports(String eventType);

    void handle(Event event);
}
