package com.boot41.cardplatform.integration.stripe.transaction;

import com.boot41.cardplatform.dto.transaction.InitiateTransactionRequest;
import java.math.BigDecimal;
import java.util.Map;

public interface StripePaymentIntentPort {

    StripePaymentIntentResult createAndConfirm(
            String stripeCustomerId,
            String paymentMethodId,
            BigDecimal amount,
            String currency,
            String idempotencyKey,
            InitiateTransactionRequest.CaptureMethod captureMethod,
            Map<String, String> metadata);

    record StripePaymentIntentResult(
            String paymentIntentId,
            String status,
            String clientSecret,
            String failureCode,
            String failureMessage,
            String requestId) {

        public boolean isAuthorized() {
            return "succeeded".equalsIgnoreCase(status) || "requires_capture".equalsIgnoreCase(status);
        }
    }
}
