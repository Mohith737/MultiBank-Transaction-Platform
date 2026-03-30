package com.boot41.cardplatform.integration.stripe.card;

import com.boot41.cardplatform.exception.UpstreamServiceException;
import com.stripe.exception.AuthenticationException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentMethod;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentMethodAttachParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StripePaymentMethodAdapter implements StripePaymentMethodPort {

    private final String secretKey;
    private final Integer connectTimeoutMs;
    private final Integer readTimeoutMs;
    private final Integer maxNetworkRetries;

    public StripePaymentMethodAdapter(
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
    public StripePaymentMethodResult retrieveAndAttach(String stripeCustomerId, String paymentMethodId, String idempotencyKey) {
        if (secretKey == null || secretKey.isBlank()) {
            throw new UpstreamServiceException(
                    "Stripe integration is not configured. Set STRIPE_SECRET_KEY.",
                    new IllegalStateException("Missing app.stripe.secret-key"));
        }

        try {
            RequestOptions requestOptions = RequestOptions.builder()
                    .setApiKey(secretKey)
                    .setIdempotencyKey("card-link:" + idempotencyKey)
                    .setConnectTimeout(connectTimeoutMs)
                    .setReadTimeout(readTimeoutMs)
                    .setMaxNetworkRetries(maxNetworkRetries)
                    .build();

            PaymentMethod paymentMethod = PaymentMethod.retrieve(paymentMethodId, requestOptions);
            if (paymentMethod == null) {
                throw new IllegalArgumentException("Stripe payment method not found");
            }
            if (!"card".equalsIgnoreCase(paymentMethod.getType())) {
                throw new IllegalArgumentException("Only card payment methods are supported");
            }
            if (paymentMethod.getCard() == null) {
                throw new IllegalArgumentException("Stripe payment method card details are missing");
            }

            String existingCustomer = paymentMethod.getCustomer();
            if (existingCustomer == null || existingCustomer.isBlank()) {
                paymentMethod.attach(PaymentMethodAttachParams.builder().setCustomer(stripeCustomerId).build(), requestOptions);
            } else if (!stripeCustomerId.equals(existingCustomer)) {
                throw new IllegalArgumentException("Payment method belongs to a different customer");
            }

            return new StripePaymentMethodResult(
                    paymentMethod.getId(),
                    paymentMethod.getCard().getBrand(),
                    paymentMethod.getCard().getLast4(),
                    paymentMethod.getCard().getExpMonth().intValue(),
                    paymentMethod.getCard().getExpYear().intValue(),
                    paymentMethod.getCard().getFingerprint());
        } catch (InvalidRequestException ex) {
            throw new IllegalArgumentException("Stripe rejected card payload", ex);
        } catch (AuthenticationException ex) {
            throw new UpstreamServiceException("Stripe authentication failed", ex);
        } catch (StripeException ex) {
            throw new UpstreamServiceException("Stripe payment method attach failed", ex);
        }
    }
}
