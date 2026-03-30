package com.boot41.cardplatform.service.dispute;

import com.boot41.cardplatform.service.webhook.StripeWebhookEventHandler;
import com.stripe.model.Event;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DisputeStripeWebhookEventHandler implements StripeWebhookEventHandler {

    private static final Set<String> SUPPORTED_TYPES = Set.of(
            "charge.dispute.created",
            "charge.dispute.updated",
            "charge.dispute.closed");

    private final DisputeService disputeService;

    @Override
    public boolean supports(String eventType) {
        return SUPPORTED_TYPES.contains(eventType);
    }

    @Override
    public void handle(Event event) {
        disputeService.handleStripeDisputeEvent(event);
    }
}
