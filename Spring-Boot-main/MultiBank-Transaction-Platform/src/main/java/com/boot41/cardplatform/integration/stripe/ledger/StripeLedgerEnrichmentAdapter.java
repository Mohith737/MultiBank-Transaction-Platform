package com.boot41.cardplatform.integration.stripe.ledger;

import com.boot41.cardplatform.exception.UpstreamServiceException;
import com.stripe.exception.AuthenticationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Charge;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StripeLedgerEnrichmentAdapter implements StripeLedgerEnrichmentPort {

    private final String secretKey;
    private final Integer connectTimeoutMs;
    private final Integer readTimeoutMs;
    private final Integer maxNetworkRetries;
    private final Set<String> allowedMetadataKeys;

    public StripeLedgerEnrichmentAdapter(
            @Value("${app.stripe.secret-key:}") String secretKey,
            @Value("${app.stripe.connect-timeout-ms:5000}") Integer connectTimeoutMs,
            @Value("${app.stripe.read-timeout-ms:10000}") Integer readTimeoutMs,
            @Value("${app.stripe.max-network-retries:2}") Integer maxNetworkRetries,
            @Value("${app.ledger.stripe-metadata-allowlist:transaction_id,bank_partner,route}") String allowedMetadataKeys) {
        this.secretKey = secretKey;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.maxNetworkRetries = maxNetworkRetries;
        this.allowedMetadataKeys = List.of(allowedMetadataKeys.split(","))
                .stream()
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toSet());
    }

    @Override
    public EnrichmentResult enrichByPaymentIntentIds(List<String> paymentIntentIds) {
        if (paymentIntentIds == null || paymentIntentIds.isEmpty()) {
            return new EnrichmentResult(Map.of(), false);
        }
        if (secretKey == null || secretKey.isBlank()) {
            throw new UpstreamServiceException(
                    "Stripe integration is not configured. Set STRIPE_SECRET_KEY.",
                    new IllegalStateException("Missing app.stripe.secret-key"));
        }

        Map<String, StripeChargeMetadata> data = new HashMap<>();
        boolean partialFailure = false;

        RequestOptions requestOptions = RequestOptions.builder()
                .setApiKey(secretKey)
                .setConnectTimeout(connectTimeoutMs)
                .setReadTimeout(readTimeoutMs)
                .setMaxNetworkRetries(maxNetworkRetries)
                .build();

        for (String paymentIntentId : new ArrayList<>(paymentIntentIds)) {
            if (paymentIntentId == null || paymentIntentId.isBlank()) {
                continue;
            }
            try {
                PaymentIntent paymentIntent = PaymentIntent.retrieve(paymentIntentId, requestOptions);
                String chargeId = paymentIntent.getLatestCharge();
                Map<String, String> metadata = new LinkedHashMap<>(filterMetadata(paymentIntent.getMetadata()));

                if (chargeId != null && !chargeId.isBlank()) {
                    Charge charge = Charge.retrieve(chargeId, requestOptions);
                    metadata.putAll(filterMetadata(charge.getMetadata()));
                }

                data.put(paymentIntentId, new StripeChargeMetadata(paymentIntentId, chargeId, metadata));
            } catch (AuthenticationException ex) {
                throw new UpstreamServiceException("Stripe authentication failed", ex);
            } catch (StripeException | RuntimeException ex) {
                partialFailure = true;
            }
        }

        return new EnrichmentResult(data, partialFailure);
    }

    private Map<String, String> filterMetadata(Map<String, String> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return Map.of();
        }

        Map<String, String> filtered = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : metadata.entrySet()) {
            String key = entry.getKey();
            if (key != null && allowedMetadataKeys.contains(key)) {
                filtered.put(key, entry.getValue());
            }
        }
        return filtered;
    }
}
