package com.boot41.cardplatform.integration.onboarding.stripe;

import com.boot41.cardplatform.dto.onboarding.RegisterUserRequest;

public interface StripeCustomerPort {
    String createCustomer(RegisterUserRequest request, String idempotencyKey);
}
