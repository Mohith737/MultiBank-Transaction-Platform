package com.boot41.cardplatform.integration.stripe.card;

public interface StripePaymentMethodPort {
    StripePaymentMethodResult retrieveAndAttach(String stripeCustomerId, String paymentMethodId, String idempotencyKey);

    record StripePaymentMethodResult(
            String paymentMethodId,
            String brand,
            String last4,
            Integer expMonth,
            Integer expYear,
            String fingerprint) {
    }
}
