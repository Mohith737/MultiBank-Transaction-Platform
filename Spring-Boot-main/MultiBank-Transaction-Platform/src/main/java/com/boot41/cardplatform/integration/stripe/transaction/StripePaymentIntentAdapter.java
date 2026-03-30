package com.boot41.cardplatform.integration.stripe.transaction;

import com.boot41.cardplatform.dto.transaction.InitiateTransactionRequest;
import com.boot41.cardplatform.exception.UpstreamServiceException;
import com.stripe.exception.AuthenticationException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StripePaymentIntentAdapter implements StripePaymentIntentPort {

    private final String secretKey;
    private final Integer connectTimeoutMs;
    private final Integer readTimeoutMs;
    private final Integer maxNetworkRetries;

    public StripePaymentIntentAdapter(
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
    public StripePaymentIntentResult createAndConfirm(
            String stripeCustomerId,
            String paymentMethodId,
            BigDecimal amount,
            String currency,
            String idempotencyKey,
            InitiateTransactionRequest.CaptureMethod captureMethod,
            Map<String, String> metadata) {

        if (secretKey == null || secretKey.isBlank()) {
            throw new UpstreamServiceException(
                    "Stripe integration is not configured. Set STRIPE_SECRET_KEY.",
                    new IllegalStateException("Missing app.stripe.secret-key"));
        }

        try {
            RequestOptions requestOptions = RequestOptions.builder()
                    .setApiKey(secretKey)
                    .setIdempotencyKey("tx-init:" + idempotencyKey)
                    .setConnectTimeout(connectTimeoutMs)
                    .setReadTimeout(readTimeoutMs)
                    .setMaxNetworkRetries(maxNetworkRetries)
                    .build();

            long minorAmount = amount.multiply(BigDecimal.valueOf(100))
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact();

            PaymentIntentCreateParams.Builder builder = PaymentIntentCreateParams.builder()
                    .setAmount(minorAmount)
                    .setCurrency(currency.toLowerCase())
                    .setCustomer(stripeCustomerId)
                    .setPaymentMethod(paymentMethodId)
                    .setConfirm(true)
                    .setOffSession(true)
                    .addPaymentMethodType("card");

            if (captureMethod == InitiateTransactionRequest.CaptureMethod.MANUAL) {
                builder.setCaptureMethod(PaymentIntentCreateParams.CaptureMethod.MANUAL);
            } else {
                builder.setCaptureMethod(PaymentIntentCreateParams.CaptureMethod.AUTOMATIC);
            }

            if (metadata != null && !metadata.isEmpty()) {
                builder.putAllMetadata(metadata);
            }

            PaymentIntent paymentIntent = PaymentIntent.create(builder.build(), requestOptions);
            String failureCode = paymentIntent.getLastPaymentError() == null
                    ? null
                    : paymentIntent.getLastPaymentError().getCode();
            String failureMessage = paymentIntent.getLastPaymentError() == null
                    ? null
                    : paymentIntent.getLastPaymentError().getMessage();

            return new StripePaymentIntentResult(
                    paymentIntent.getId(),
                    paymentIntent.getStatus(),
                    paymentIntent.getClientSecret(),
                    failureCode,
                    failureMessage,
                    paymentIntent.getLastResponse() == null ? null : paymentIntent.getLastResponse().requestId());
        } catch (InvalidRequestException ex) {
            throw new IllegalArgumentException("Stripe rejected payment authorization payload", ex);
        } catch (AuthenticationException ex) {
            throw new UpstreamServiceException("Stripe authentication failed", ex);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Invalid amount for authorization", ex);
        } catch (StripeException ex) {
            throw new UpstreamServiceException("Stripe payment authorization failed", ex);
        }
    }
}
