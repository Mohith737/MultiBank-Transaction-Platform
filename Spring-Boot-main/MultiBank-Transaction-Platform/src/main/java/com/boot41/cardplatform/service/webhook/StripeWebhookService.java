package com.boot41.cardplatform.service.webhook;

import com.boot41.cardplatform.dto.dispute.StripeWebhookAcceptResponse;
import com.boot41.cardplatform.entity.onboarding.WebhookEventEntity;
import com.boot41.cardplatform.exception.IdempotencyConflictException;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.repository.onboarding.WebhookEventRepository;
import com.boot41.cardplatform.security.StripeWebhookVerifier;
import com.stripe.model.Event;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StripeWebhookService {

    private static final String WEBHOOK_SOURCE = "STRIPE";

    private final StripeWebhookVerifier stripeWebhookVerifier;
    private final IdempotencyService idempotencyService;
    private final WebhookEventRepository webhookEventRepository;
    private final List<StripeWebhookEventHandler> handlers;

    @Transactional
    public StripeWebhookAcceptResponse handle(String signature, String rawPayload) {
        Event event = stripeWebhookVerifier.verifyAndConstruct(rawPayload, signature);
        String eventId = event.getId();
        String payloadHash = idempotencyService.hash(rawPayload);

        Optional<WebhookEventEntity> existing = webhookEventRepository.findBySourceAndEventId(WEBHOOK_SOURCE, eventId);
        if (existing.isPresent()) {
            WebhookEventEntity existingEvent = existing.get();
            if (!payloadHash.equals(existingEvent.getPayloadHash())) {
                throw new IdempotencyConflictException("Webhook event id reused with a different payload");
            }
            return new StripeWebhookAcceptResponse(true);
        }

        WebhookEventEntity webhookEvent = new WebhookEventEntity();
        webhookEvent.setSource(WEBHOOK_SOURCE);
        webhookEvent.setEventId(eventId);
        webhookEvent.setPayloadHash(payloadHash);
        webhookEvent.setStatus("RECEIVED");
        webhookEventRepository.save(webhookEvent);

        try {
            for (StripeWebhookEventHandler handler : handlers) {
                if (handler.supports(event.getType())) {
                    handler.handle(event);
                }
            }
            webhookEvent.setStatus("PROCESSED");
            webhookEventRepository.save(webhookEvent);
        } catch (RuntimeException ex) {
            webhookEvent.setStatus("FAILED");
            webhookEvent.setErrorMessage(truncate(ex.getMessage(), 255));
            webhookEventRepository.save(webhookEvent);
            throw ex;
        }

        return new StripeWebhookAcceptResponse(true);
    }

    private String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
