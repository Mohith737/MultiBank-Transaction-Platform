package com.boot41.cardplatform.integration.stripe.dispute;

import com.boot41.cardplatform.exception.UpstreamServiceException;
import com.stripe.exception.AuthenticationException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.Charge;
import com.stripe.model.Dispute;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StripeDisputeAdapter implements StripeDisputePort {

    private final String secretKey;
    private final Integer connectTimeoutMs;
    private final Integer readTimeoutMs;
    private final Integer maxNetworkRetries;

    public StripeDisputeAdapter(
            @Value("${app.stripe.secret-key:}") String secretKey,
            @Value("${app.stripe.connect-timeout-ms:5000}") Integer connectTimeoutMs,
            @Value("${app.stripe.read-timeout-ms:10000}") Integer readTimeoutMs,
            @Value("${app.stripe.max-network-retries:2}") Integer maxNetworkRetries) {
        this.secretKey = secretKey;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.maxNetworkRetries = maxNetworkRetries;
    }

    @Override
    public Optional<StripeDisputeSnapshot> findDisputeForPaymentIntent(String paymentIntentId) {
        if (paymentIntentId == null || paymentIntentId.isBlank()) {
            return Optional.empty();
        }
        try {
            RequestOptions requestOptions = requestOptions(null);
            PaymentIntent paymentIntent = PaymentIntent.retrieve(paymentIntentId, requestOptions);
            String chargeId = paymentIntent == null ? null : paymentIntent.getLatestCharge();
            if (chargeId == null || chargeId.isBlank()) {
                return Optional.empty();
            }

            Map<String, Object> params = new HashMap<>();
            params.put("charge", chargeId);
            params.put("limit", 1);
            List<Dispute> disputes = Dispute.list(params, requestOptions).getData();
            if (disputes == null || disputes.isEmpty()) {
                return Optional.empty();
            }

            Dispute dispute = disputes.get(0);
            return Optional.of(toSnapshot(dispute));
        } catch (InvalidRequestException ex) {
            throw new IllegalArgumentException("Stripe rejected dispute lookup request", ex);
        } catch (AuthenticationException ex) {
            throw new UpstreamServiceException("Stripe authentication failed", ex);
        } catch (StripeException ex) {
            throw new UpstreamServiceException("Stripe dispute lookup failed", ex);
        }
    }

    @Override
    public StripeDisputeSnapshot submitEvidence(
            String stripeDisputeId,
            DisputeEvidencePayload evidence,
            String idempotencyKey) {
        try {
            RequestOptions requestOptions = requestOptions("dispute-submit:" + idempotencyKey);

            Map<String, Object> params = new HashMap<>();
            Map<String, Object> evidenceMap = new HashMap<>();
            StringBuilder uncategorizedText = new StringBuilder();

            putIfNotBlank(evidenceMap, "product_description", evidence.productDescription());
            putIfNotBlank(evidenceMap, "shipping_tracking_number", evidence.shippingTrackingNumber());
            appendTextEvidence(uncategorizedText, "Customer communication", evidence.customerCommunication());
            appendTextEvidence(uncategorizedText, "Refund policy", evidence.refundPolicy());
            appendTextEvidence(uncategorizedText, "Additional notes", evidence.uncategorizedText());
            putIfNotBlank(evidenceMap, "uncategorized_text", trimToNull(uncategorizedText.toString()));

            if (!evidenceMap.isEmpty()) {
                params.put("evidence", evidenceMap);
            }
            params.put("submit", true);

            Dispute dispute = Dispute.retrieve(stripeDisputeId, requestOptions);
            Dispute updated = dispute.update(params, requestOptions);
            return toSnapshot(updated);
        } catch (InvalidRequestException ex) {
            throw new IllegalArgumentException("Stripe rejected dispute evidence payload", ex);
        } catch (AuthenticationException ex) {
            throw new UpstreamServiceException("Stripe authentication failed", ex);
        } catch (StripeException ex) {
            throw new UpstreamServiceException("Stripe dispute evidence submission failed", ex);
        }
    }

    @Override
    public Optional<String> resolvePaymentIntentIdByChargeId(String chargeId) {
        if (chargeId == null || chargeId.isBlank()) {
            return Optional.empty();
        }
        try {
            Charge charge = Charge.retrieve(chargeId, requestOptions(null));
            return Optional.ofNullable(charge.getPaymentIntent());
        } catch (InvalidRequestException ex) {
            throw new IllegalArgumentException("Stripe rejected charge lookup request", ex);
        } catch (AuthenticationException ex) {
            throw new UpstreamServiceException("Stripe authentication failed", ex);
        } catch (StripeException ex) {
            throw new UpstreamServiceException("Stripe charge lookup failed", ex);
        }
    }

    private RequestOptions requestOptions(String idempotencyKey) {
        if (secretKey == null || secretKey.isBlank()) {
            throw new UpstreamServiceException(
                    "Stripe integration is not configured. Set STRIPE_SECRET_KEY.",
                    new IllegalStateException("Missing app.stripe.secret-key"));
        }

        RequestOptions.RequestOptionsBuilder builder = RequestOptions.builder()
                .setApiKey(secretKey)
                .setConnectTimeout(connectTimeoutMs)
                .setReadTimeout(readTimeoutMs)
                .setMaxNetworkRetries(maxNetworkRetries);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            builder.setIdempotencyKey(idempotencyKey);
        }
        return builder.build();
    }

    private StripeDisputeSnapshot toSnapshot(Dispute dispute) {
        OffsetDateTime dueBy = dispute.getEvidenceDetails() == null || dispute.getEvidenceDetails().getDueBy() == null
                ? null
                : OffsetDateTime.ofInstant(Instant.ofEpochSecond(dispute.getEvidenceDetails().getDueBy()), ZoneOffset.UTC);

        return new StripeDisputeSnapshot(
                dispute.getId(),
                dispute.getCharge(),
                dispute.getStatus(),
                dispute.getReason(),
                dueBy,
                dispute.getAmount(),
                dispute.getCurrency());
    }

    private void putIfNotBlank(Map<String, Object> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value);
        }
    }

    private void appendTextEvidence(StringBuilder builder, String label, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (builder.length() > 0) {
            builder.append('\n');
        }
        builder.append(label).append(": ").append(value.trim());
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
