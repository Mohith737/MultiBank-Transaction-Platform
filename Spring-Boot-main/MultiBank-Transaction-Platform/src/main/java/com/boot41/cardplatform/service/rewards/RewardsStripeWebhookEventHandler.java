package com.boot41.cardplatform.service.rewards;

import com.boot41.cardplatform.service.webhook.StripeWebhookEventHandler;
import com.stripe.model.Event;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RewardsStripeWebhookEventHandler implements StripeWebhookEventHandler {

    private final RewardEarnService rewardEarnService;

    @Override
    public boolean supports(String eventType) {
        return "payment_intent.succeeded".equals(eventType);
    }

    @Override
    public void handle(Event event) {
        rewardEarnService.handlePaymentIntentSucceeded(event);
    }
}
