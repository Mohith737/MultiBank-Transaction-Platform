package com.boot41.cardplatform.event.onboarding;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UserRegisteredEvent(
        UUID userId,
        String email,
        String stripeCustomerId,
        OffsetDateTime occurredAt) {
}
