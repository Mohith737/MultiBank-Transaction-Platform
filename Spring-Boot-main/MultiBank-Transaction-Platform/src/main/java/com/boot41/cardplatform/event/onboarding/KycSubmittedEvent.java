package com.boot41.cardplatform.event.onboarding;

import java.time.OffsetDateTime;
import java.util.UUID;

public record KycSubmittedEvent(
        UUID userId,
        UUID kycCaseId,
        OffsetDateTime occurredAt) {
}
