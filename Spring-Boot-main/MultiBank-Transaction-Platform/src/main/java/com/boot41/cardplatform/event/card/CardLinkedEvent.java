package com.boot41.cardplatform.event.card;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CardLinkedEvent(
        UUID cardId,
        UUID userId,
        String bankPartnerCode,
        String brand,
        String last4,
        OffsetDateTime occurredAt) {
}
