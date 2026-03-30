package com.boot41.cardplatform.integration.onboarding.stripe;

import com.boot41.cardplatform.dto.onboarding.RegisterUserRequest;
import com.boot41.cardplatform.exception.UpstreamServiceException;
import com.stripe.exception.AuthenticationException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.Customer;
import com.stripe.net.RequestOptions;
import com.stripe.param.CustomerCreateParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StripeCustomerAdapter implements StripeCustomerPort {

    private final String secretKey;
    private final Integer connectTimeoutMs;
    private final Integer readTimeoutMs;
    private final Integer maxNetworkRetries;

    public StripeCustomerAdapter(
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
    public String createCustomer(RegisterUserRequest request, String idempotencyKey) {
        if (secretKey == null || secretKey.isBlank()) {
            throw new UpstreamServiceException(
                    "Stripe integration is not configured. Set STRIPE_SECRET_KEY.",
                    new IllegalStateException("Missing app.stripe.secret-key"));
        }

        try {
            CustomerCreateParams params = CustomerCreateParams.builder()
                    .setName(request.fullName())
                    .setEmail(request.email())
                    .setPhone(request.phone())
                    .putMetadata("flow", "onboarding")
                    .putMetadata("countryCode", request.countryCode())
                    .build();

            RequestOptions requestOptions = RequestOptions.builder()
                    .setApiKey(secretKey)
                    .setIdempotencyKey("register:" + idempotencyKey)
                    .setConnectTimeout(connectTimeoutMs)
                    .setReadTimeout(readTimeoutMs)
                    .setMaxNetworkRetries(maxNetworkRetries)
                    .build();

            Customer customer = Customer.create(params, requestOptions);
            return customer.getId();
        } catch (InvalidRequestException ex) {
            throw new IllegalArgumentException("Stripe rejected customer payload", ex);
        } catch (AuthenticationException ex) {
            throw new UpstreamServiceException("Stripe authentication failed", ex);
        } catch (StripeException ex) {
            throw new UpstreamServiceException("Stripe customer creation failed", ex);
        }
    }
}
