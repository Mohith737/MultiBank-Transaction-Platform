package com.boot41.cardplatform.repository.onboarding;

import com.boot41.cardplatform.entity.onboarding.WebhookEventEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEventRepository extends JpaRepository<WebhookEventEntity, Long> {
    Optional<WebhookEventEntity> findBySourceAndEventId(String source, String eventId);
}
