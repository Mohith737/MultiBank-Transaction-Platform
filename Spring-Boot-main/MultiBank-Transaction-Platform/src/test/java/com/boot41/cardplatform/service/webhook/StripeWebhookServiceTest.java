package com.boot41.cardplatform.service.webhook;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;

import com.boot41.cardplatform.entity.onboarding.WebhookEventEntity;
import com.boot41.cardplatform.exception.IdempotencyConflictException;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.repository.onboarding.WebhookEventRepository;
import com.boot41.cardplatform.security.StripeWebhookVerifier;
import com.stripe.model.Event;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StripeWebhookServiceTest {

    @Mock
    private StripeWebhookVerifier stripeWebhookVerifier;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private WebhookEventRepository webhookEventRepository;

    @Mock
    private StripeWebhookEventHandler handler;

    @InjectMocks
    private StripeWebhookService stripeWebhookService;

    @Test
    void handle_whenSameEventIdDifferentHash_throwsConflict() {
        Event event = mock(Event.class);
        when(event.getId()).thenReturn("evt_1");

        WebhookEventEntity existing = new WebhookEventEntity();
        existing.setSource("STRIPE");
        existing.setEventId("evt_1");
        existing.setPayloadHash("old");

        stripeWebhookService = new StripeWebhookService(
                stripeWebhookVerifier,
                idempotencyService,
                webhookEventRepository,
                List.of(handler));

        when(stripeWebhookVerifier.verifyAndConstruct("{}", "sig")).thenReturn(event);
        when(idempotencyService.hash("{}")).thenReturn("new");
        when(webhookEventRepository.findBySourceAndEventId("STRIPE", "evt_1")).thenReturn(Optional.of(existing));

        assertThrows(
                IdempotencyConflictException.class,
                () -> stripeWebhookService.handle("sig", "{}"));

        verify(handler, never()).handle(any());
    }

    @Test
    void handle_dispatchesSupportedHandlers() {
        Event event = mock(Event.class);
        when(event.getId()).thenReturn("evt_2");
        when(event.getType()).thenReturn("payment_intent.succeeded");

        stripeWebhookService = new StripeWebhookService(
                stripeWebhookVerifier,
                idempotencyService,
                webhookEventRepository,
                List.of(handler));

        when(stripeWebhookVerifier.verifyAndConstruct("{}", "sig")).thenReturn(event);
        when(idempotencyService.hash("{}")).thenReturn("hash");
        when(webhookEventRepository.findBySourceAndEventId("STRIPE", "evt_2")).thenReturn(Optional.empty());
        when(handler.supports("payment_intent.succeeded")).thenReturn(true);

        stripeWebhookService.handle("sig", "{}");

        verify(handler).handle(eq(event));
    }
}
