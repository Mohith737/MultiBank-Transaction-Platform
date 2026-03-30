package com.boot41.cardplatform.integration.stripe.ledger;

import java.util.List;
import java.util.Map;

public interface StripeLedgerEnrichmentPort {

    EnrichmentResult enrichByPaymentIntentIds(List<String> paymentIntentIds);

    record EnrichmentResult(
            Map<String, StripeChargeMetadata> metadataByPaymentIntentId,
            boolean partialFailure) {
    }

    record StripeChargeMetadata(
            String paymentIntentId,
            String chargeId,
            Map<String, String> metadata) {
    }
}
