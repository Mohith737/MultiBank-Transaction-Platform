package com.boot41.cardplatform.event.onboarding;

import java.time.OffsetDateTime;
import java.util.UUID;

public record KycApprovedEvent(
        UUID userId,
        UUID kycCaseId,
        String providerRefId,
        OffsetDateTime occurredAt) {
}
