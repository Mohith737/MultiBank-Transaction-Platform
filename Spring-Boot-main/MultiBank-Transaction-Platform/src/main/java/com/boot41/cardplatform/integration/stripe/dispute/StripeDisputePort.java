package com.boot41.cardplatform.integration.stripe.dispute;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface StripeDisputePort {

    Optional<StripeDisputeSnapshot> findDisputeForPaymentIntent(String paymentIntentId);

    StripeDisputeSnapshot submitEvidence(
            String stripeDisputeId,
            DisputeEvidencePayload evidence,
            String idempotencyKey);

    Optional<String> resolvePaymentIntentIdByChargeId(String chargeId);

    record DisputeEvidencePayload(
            String productDescription,
            String customerCommunication,
            String refundPolicy,
            String shippingTrackingNumber,
            String uncategorizedText) {
    }

    record StripeDisputeSnapshot(
            String disputeId,
            String chargeId,
            String status,
            String reason,
            OffsetDateTime dueBy,
            Long amount,
            String currency) {
    }
}
