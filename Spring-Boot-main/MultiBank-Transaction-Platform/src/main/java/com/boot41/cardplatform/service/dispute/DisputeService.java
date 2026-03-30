package com.boot41.cardplatform.service.dispute;

import com.boot41.cardplatform.dto.dispute.DisputeDetailsResponse;
import com.boot41.cardplatform.dto.dispute.RaiseDisputeRequest;
import com.boot41.cardplatform.dto.dispute.RaiseDisputeResponse;
import com.boot41.cardplatform.dto.dispute.StripeWebhookAcceptResponse;
import com.boot41.cardplatform.dto.dispute.SubmitDisputeEvidenceResponse;
import com.boot41.cardplatform.dto.dispute.UpsertDisputeEvidenceRequest;
import com.boot41.cardplatform.dto.dispute.UpsertDisputeEvidenceResponse;
import com.boot41.cardplatform.entity.dispute.DisputeEntity;
import com.boot41.cardplatform.entity.dispute.DisputeEvidenceEntity;
import com.boot41.cardplatform.entity.dispute.DisputeResolution;
import com.boot41.cardplatform.entity.dispute.DisputeStatus;
import com.boot41.cardplatform.entity.dispute.DisputeStatusHistoryEntity;
import com.boot41.cardplatform.entity.dispute.DisputeStatusSource;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.entity.onboarding.WebhookEventEntity;
import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import com.boot41.cardplatform.event.dispute.DisputeEvidenceSubmittedEvent;
import com.boot41.cardplatform.event.dispute.DisputeEvidenceUpdatedEvent;
import com.boot41.cardplatform.event.dispute.DisputeRaisedEvent;
import com.boot41.cardplatform.event.dispute.DisputeResolvedLostEvent;
import com.boot41.cardplatform.event.dispute.DisputeResolvedWonEvent;
import com.boot41.cardplatform.event.dispute.DisputeStatusUpdatedEvent;
import com.boot41.cardplatform.exception.BusinessRuleViolationException;
import com.boot41.cardplatform.exception.DuplicateResourceException;
import com.boot41.cardplatform.exception.IdempotencyConflictException;
import com.boot41.cardplatform.exception.ResourceNotFoundException;
import com.boot41.cardplatform.idempotency.IdempotencyReplay;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.integration.stripe.dispute.StripeDisputePort;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.repository.dispute.DisputeEvidenceRepository;
import com.boot41.cardplatform.repository.dispute.DisputeRepository;
import com.boot41.cardplatform.repository.dispute.DisputeStatusHistoryRepository;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.onboarding.WebhookEventRepository;
import com.boot41.cardplatform.repository.transaction.TransactionRepository;
import com.boot41.cardplatform.security.StripeWebhookVerifier;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.model.Dispute;
import com.stripe.model.Event;
import com.stripe.model.StripeObject;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class DisputeService {

    private static final String WEBHOOK_SOURCE = "STRIPE";
    private static final String IDEMPOTENCY_SCOPE_RAISE_PREFIX = "DISPUTE_RAISE";
    private static final String IDEMPOTENCY_SCOPE_SUBMIT_PREFIX = "DISPUTE_SUBMIT";
    private static final Set<DisputeStatus> TERMINAL_STATUSES = EnumSet.of(
            DisputeStatus.WON,
            DisputeStatus.LOST,
            DisputeStatus.CLOSED);

    private final UserRepository userRepository;
    private final TransactionRepository transactionRepository;
    private final DisputeRepository disputeRepository;
    private final DisputeEvidenceRepository disputeEvidenceRepository;
    private final DisputeStatusHistoryRepository disputeStatusHistoryRepository;
    private final WebhookEventRepository webhookEventRepository;
    private final IdempotencyService idempotencyService;
    private final StripeDisputePort stripeDisputePort;
    private final StripeWebhookVerifier stripeWebhookVerifier;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    @Transactional
    public RaiseDisputeResponse raiseDispute(UUID userId, RaiseDisputeRequest request, String idempotencyKey) {
        String scope = IDEMPOTENCY_SCOPE_RAISE_PREFIX + ":" + userId;
        String payload = toJson(request);

        Optional<IdempotencyReplay> replay = idempotencyService.begin(scope, idempotencyKey, payload);
        if (replay.isPresent()) {
            return fromJson(replay.get().responseBody(), RaiseDisputeResponse.class);
        }

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        TransactionEntity transaction = transactionRepository.findByIdAndUser_Id(request.transactionId(), userId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found for user"));

        validateEligibility(transaction, request.amount(), request.currency());

        if (disputeRepository.existsByTransaction_IdAndStatusNotIn(transaction.getId(), TERMINAL_STATUSES)) {
            throw new DuplicateResourceException("An active dispute already exists for this transaction");
        }

        DisputeEntity dispute = new DisputeEntity();
        dispute.setUser(user);
        dispute.setTransaction(transaction);
        dispute.setReason(request.reason());
        dispute.setAmount(request.amount());
        dispute.setCurrency(request.currency());
        dispute.setOpenedAt(OffsetDateTime.now(ZoneOffset.UTC));
        dispute.setStatus(DisputeStatus.WAITING_STRIPE_DISPUTE);

        Optional<StripeDisputePort.StripeDisputeSnapshot> stripeSnapshot = stripeDisputePort
                .findDisputeForPaymentIntent(transaction.getStripePaymentIntentId());
        if (stripeSnapshot.isPresent()) {
            StripeDisputePort.StripeDisputeSnapshot snapshot = stripeSnapshot.get();
            dispute.setStripeDisputeId(snapshot.disputeId());
            dispute.setStripeChargeId(snapshot.chargeId());
            dispute.setLatestStripeStatus(snapshot.status());
            dispute.setStatus(DisputeStatusMapper.fromStripeStatus(snapshot.status()));
            applyResolutionIfTerminal(dispute, dispute.getStatus());
        }

        dispute = disputeRepository.save(dispute);

        appendStatusHistory(
                dispute,
                dispute.getStatus(),
                stripeSnapshot.isPresent() ? DisputeStatusSource.SYSTEM_SYNC : DisputeStatusSource.USER_ACTION,
                null,
                request.description());

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        outboxService.publish(
                "dispute.raised.v1",
                dispute.getId().toString(),
                new DisputeRaisedEvent(
                        dispute.getId(),
                        userId,
                        transaction.getId(),
                        dispute.getReason().name(),
                        dispute.getAmount(),
                        dispute.getCurrency(),
                        now));

        if (stripeSnapshot.isPresent()) {
            outboxService.publish(
                    "dispute.status.updated.v1",
                    dispute.getId().toString(),
                    new DisputeStatusUpdatedEvent(
                            dispute.getId(),
                            userId,
                            dispute.getStripeDisputeId(),
                            dispute.getStatus().name(),
                            now));
        }

        RaiseDisputeResponse response = new RaiseDisputeResponse(
                dispute.getId(),
                transaction.getId(),
                dispute.getStripeDisputeId(),
                dispute.getStatus().name(),
                dispute.getReason().name(),
                dispute.getAmount(),
                dispute.getCurrency(),
                dispute.getCreatedAt());

        idempotencyService.complete(scope, idempotencyKey, HttpStatus.CREATED.value(), toJson(response));
        return response;
    }

    @Transactional
    public UpsertDisputeEvidenceResponse upsertEvidence(UUID userId, UUID disputeId, UpsertDisputeEvidenceRequest request) {
        DisputeEntity dispute = disputeRepository.findByIdAndUser_Id(disputeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found for user"));

        if (TERMINAL_STATUSES.contains(dispute.getStatus())) {
            throw new BusinessRuleViolationException("Evidence cannot be modified for terminal dispute state");
        }

        DisputeEvidenceEntity evidence = disputeEvidenceRepository.findByDispute_Id(disputeId)
                .orElseGet(() -> {
                    DisputeEvidenceEntity created = new DisputeEvidenceEntity();
                    created.setDispute(dispute);
                    return created;
                });

        evidence.setProductDescription(trimToNull(request.productDescription()));
        evidence.setCustomerCommunication(trimToNull(request.customerCommunication()));
        evidence.setRefundPolicy(trimToNull(request.refundPolicy()));
        evidence.setShippingTrackingNumber(trimToNull(request.shippingTrackingNumber()));
        evidence.setUncategorizedText(trimToNull(request.uncategorizedText()));

        disputeEvidenceRepository.save(evidence);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        outboxService.publish(
                "dispute.evidence.updated.v1",
                dispute.getId().toString(),
                new DisputeEvidenceUpdatedEvent(dispute.getId(), userId, now));

        return new UpsertDisputeEvidenceResponse(dispute.getId(), dispute.getStatus().name(), now);
    }

    @Transactional
    public SubmitDisputeEvidenceResponse submitEvidence(UUID userId, UUID disputeId, String idempotencyKey) {
        String scope = buildSubmitIdempotencyScope(userId, disputeId);
        String requestPayload = buildSubmitIdempotencyPayload(disputeId);
        Optional<IdempotencyReplay> replay = idempotencyService.begin(scope, idempotencyKey, requestPayload);
        if (replay.isPresent()) {
            return fromJson(replay.get().responseBody(), SubmitDisputeEvidenceResponse.class);
        }

        DisputeEntity dispute = disputeRepository.findByIdAndUser_Id(disputeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found for user"));

        if (TERMINAL_STATUSES.contains(dispute.getStatus())) {
            throw new BusinessRuleViolationException("Cannot submit evidence for terminal dispute state");
        }
        if (dispute.getStripeDisputeId() == null || dispute.getStripeDisputeId().isBlank()) {
            throw new BusinessRuleViolationException("Stripe dispute is not linked yet; retry after webhook sync");
        }

        DisputeEvidenceEntity evidence = disputeEvidenceRepository.findByDispute_Id(disputeId)
                .orElseThrow(() -> new BusinessRuleViolationException("Evidence draft is required before submission"));

        StripeDisputePort.StripeDisputeSnapshot snapshot = stripeDisputePort.submitEvidence(
                dispute.getStripeDisputeId(),
                new StripeDisputePort.DisputeEvidencePayload(
                        evidence.getProductDescription(),
                        evidence.getCustomerCommunication(),
                        evidence.getRefundPolicy(),
                        evidence.getShippingTrackingNumber(),
                        evidence.getUncategorizedText()),
                idempotencyKey);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        evidence.setSubmittedToStripe(true);
        evidence.setLastSubmittedAt(now);

        DisputeStatus nextStatus = DisputeStatusMapper.fromStripeStatus(snapshot.status());
        DisputeStatus previousStatus = dispute.getStatus();
        dispute.setStatus(nextStatus);
        dispute.setSubmittedAt(now);
        dispute.setLatestStripeStatus(snapshot.status());
        dispute.setStripeChargeId(snapshot.chargeId());
        applyResolutionIfTerminal(dispute, nextStatus);

        disputeEvidenceRepository.save(evidence);
        disputeRepository.save(dispute);

        appendStatusHistory(dispute, nextStatus, DisputeStatusSource.USER_ACTION, null, "Evidence submitted to Stripe");

        outboxService.publish(
                "dispute.evidence.submitted.v1",
                dispute.getId().toString(),
                new DisputeEvidenceSubmittedEvent(dispute.getId(), userId, dispute.getStripeDisputeId(), now));

        publishStatusOutbox(dispute, previousStatus, nextStatus, now);

        SubmitDisputeEvidenceResponse response = new SubmitDisputeEvidenceResponse(
                dispute.getId(),
                dispute.getStripeDisputeId(),
                dispute.getStatus().name(),
                now);

        idempotencyService.complete(scope, idempotencyKey, HttpStatus.ACCEPTED.value(), toJson(response));
        return response;
    }

    private String buildSubmitIdempotencyScope(UUID userId, UUID disputeId) {
        // cp_idempotency_records.scope is varchar(64); this format remains bounded and dispute-specific.
        String disputeHashPrefix = idempotencyService.hash(disputeId.toString()).substring(0, 12);
        return IDEMPOTENCY_SCOPE_SUBMIT_PREFIX + ":" + userId + ":" + disputeHashPrefix;
    }

    private String buildSubmitIdempotencyPayload(UUID disputeId) {
        return "{\"disputeId\":\"" + disputeId + "\"}";
    }

    @Transactional(readOnly = true)
    public DisputeDetailsResponse getDispute(UUID userId, UUID disputeId) {
        DisputeEntity dispute = disputeRepository.findByIdAndUser_Id(disputeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found for user"));

        List<DisputeDetailsResponse.TimelineItem> timeline = disputeStatusHistoryRepository
                .findByDispute_IdOrderByOccurredAtAscCreatedAtAsc(disputeId)
                .stream()
                .map(item -> new DisputeDetailsResponse.TimelineItem(
                        item.getStatus().name(),
                        item.getOccurredAt(),
                        item.getSource().name(),
                        item.getNote()))
                .toList();

        return new DisputeDetailsResponse(
                dispute.getId(),
                dispute.getTransaction().getId(),
                dispute.getStripeDisputeId(),
                dispute.getStatus().name(),
                dispute.getReason().name(),
                dispute.getAmount(),
                dispute.getCurrency(),
                timeline);
    }

    @Transactional
    public StripeWebhookAcceptResponse handleStripeWebhook(String signature, String rawPayload) {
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
            handleStripeDisputeEvent(event);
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

    @Transactional
    public void handleStripeDisputeEvent(Event event) {
        if (!"charge.dispute.created".equals(event.getType())
                && !"charge.dispute.updated".equals(event.getType())
                && !"charge.dispute.closed".equals(event.getType())) {
            return;
        }

        StripeObject object = event.getDataObjectDeserializer().getObject()
                .orElseThrow(() -> new IllegalArgumentException("Invalid Stripe dispute webhook payload"));
        if (!(object instanceof Dispute stripeDispute)) {
            throw new IllegalArgumentException("Webhook payload is not a Stripe dispute object");
        }

        DisputeEntity dispute = resolveDisputeEntity(stripeDispute)
                .orElseGet(() -> createDisputeFromWebhook(stripeDispute));

        if (dispute == null) {
            log.warn("Stripe dispute webhook ignored. stripeDisputeId={} could not map to local transaction", stripeDispute.getId());
            return;
        }

        DisputeStatus nextStatus = DisputeStatusMapper.fromStripeStatus(stripeDispute.getStatus());
        DisputeStatus previousStatus = dispute.getStatus();

        dispute.setStripeDisputeId(stripeDispute.getId());
        dispute.setStripeChargeId(stripeDispute.getCharge());
        dispute.setLatestStripeStatus(stripeDispute.getStatus());
        dispute.setStatus(nextStatus);
        applyResolutionIfTerminal(dispute, nextStatus);

        disputeRepository.save(dispute);

        appendStatusHistory(
                dispute,
                nextStatus,
                DisputeStatusSource.STRIPE_WEBHOOK,
                event.getId(),
                "Stripe event: " + event.getType());

        publishStatusOutbox(dispute, previousStatus, nextStatus, OffsetDateTime.now(ZoneOffset.UTC));
    }

    private Optional<DisputeEntity> resolveDisputeEntity(Dispute stripeDispute) {
        if (stripeDispute.getId() != null) {
            Optional<DisputeEntity> byDisputeId = disputeRepository.findByStripeDisputeId(stripeDispute.getId());
            if (byDisputeId.isPresent()) {
                return byDisputeId;
            }
        }

        String chargeId = stripeDispute.getCharge();
        if (chargeId == null || chargeId.isBlank()) {
            return Optional.empty();
        }

        Optional<String> paymentIntentId = stripeDisputePort.resolvePaymentIntentIdByChargeId(chargeId);
        if (paymentIntentId.isEmpty()) {
            return Optional.empty();
        }

        return transactionRepository.findByStripePaymentIntentId(paymentIntentId.get())
                .flatMap(tx -> disputeRepository.findByStripeDisputeId(stripeDispute.getId())
                        .or(() -> disputeRepository.findFirstByTransaction_IdAndStatusNotIn(tx.getId(), TERMINAL_STATUSES)));
    }

    private DisputeEntity createDisputeFromWebhook(Dispute stripeDispute) {
        String chargeId = stripeDispute.getCharge();
        if (chargeId == null || chargeId.isBlank()) {
            return null;
        }

        Optional<String> paymentIntentId = stripeDisputePort.resolvePaymentIntentIdByChargeId(chargeId);
        if (paymentIntentId.isEmpty()) {
            return null;
        }

        TransactionEntity transaction = transactionRepository.findByStripePaymentIntentId(paymentIntentId.get())
                .orElse(null);
        if (transaction == null) {
            return null;
        }

        if (disputeRepository.existsByTransaction_IdAndStatusNotIn(transaction.getId(), TERMINAL_STATUSES)) {
            return disputeRepository.findFirstByTransaction_IdAndStatusNotIn(transaction.getId(), TERMINAL_STATUSES)
                    .orElse(null);
        }

        DisputeEntity created = new DisputeEntity();
        created.setUser(transaction.getUser());
        created.setTransaction(transaction);
        created.setReason(mapReason(stripeDispute.getReason()));
        created.setAmount(convertMinorToMajor(stripeDispute.getAmount()));
        created.setCurrency(normalizeCurrency(stripeDispute.getCurrency()));
        created.setStatus(DisputeStatusMapper.fromStripeStatus(stripeDispute.getStatus()));
        created.setStripeDisputeId(stripeDispute.getId());
        created.setStripeChargeId(stripeDispute.getCharge());
        created.setLatestStripeStatus(stripeDispute.getStatus());
        created.setOpenedAt(OffsetDateTime.now(ZoneOffset.UTC));
        applyResolutionIfTerminal(created, created.getStatus());

        return disputeRepository.save(created);
    }

    private void publishStatusOutbox(
            DisputeEntity dispute,
            DisputeStatus previousStatus,
            DisputeStatus nextStatus,
            OffsetDateTime occurredAt) {
        if (previousStatus == nextStatus) {
            return;
        }

        outboxService.publish(
                "dispute.status.updated.v1",
                dispute.getId().toString(),
                new DisputeStatusUpdatedEvent(
                        dispute.getId(),
                        dispute.getUser().getId(),
                        dispute.getStripeDisputeId(),
                        nextStatus.name(),
                        occurredAt));

        if (nextStatus == DisputeStatus.WON) {
            outboxService.publish(
                    "dispute.resolved.won.v1",
                    dispute.getId().toString(),
                    new DisputeResolvedWonEvent(
                            dispute.getId(),
                            dispute.getUser().getId(),
                            dispute.getStripeDisputeId(),
                            occurredAt));
        } else if (nextStatus == DisputeStatus.LOST) {
            outboxService.publish(
                    "dispute.resolved.lost.v1",
                    dispute.getId().toString(),
                    new DisputeResolvedLostEvent(
                            dispute.getId(),
                            dispute.getUser().getId(),
                            dispute.getStripeDisputeId(),
                            occurredAt));
        }
    }

    private void validateEligibility(TransactionEntity transaction, BigDecimal amount, String currency) {
        if (transaction.getStatus() != TransactionStatus.AUTHORIZED) {
            throw new BusinessRuleViolationException("Transaction is not eligible for dispute in current status");
        }
        if (transaction.getStripePaymentIntentId() == null || transaction.getStripePaymentIntentId().isBlank()) {
            throw new BusinessRuleViolationException("Transaction is not linked with Stripe authorization details");
        }
        if (transaction.getAmount().compareTo(amount) != 0) {
            throw new BusinessRuleViolationException("Dispute amount must match transaction amount for v1");
        }
        if (!normalizeCurrency(transaction.getCurrency()).equals(normalizeCurrency(currency))) {
            throw new BusinessRuleViolationException("Dispute currency must match transaction currency");
        }
    }

    private void appendStatusHistory(
            DisputeEntity dispute,
            DisputeStatus status,
            DisputeStatusSource source,
            String stripeEventId,
            String note) {
        DisputeStatusHistoryEntity history = new DisputeStatusHistoryEntity();
        history.setDispute(dispute);
        history.setStatus(status);
        history.setSource(source);
        history.setStripeEventId(stripeEventId);
        history.setNote(truncate(trimToNull(note), 255));
        history.setOccurredAt(OffsetDateTime.now(ZoneOffset.UTC));
        disputeStatusHistoryRepository.save(history);
    }

    private void applyResolutionIfTerminal(DisputeEntity dispute, DisputeStatus status) {
        DisputeResolution resolution = DisputeStatusMapper.resolutionFor(status);
        if (resolution != null) {
            dispute.setResolution(resolution);
            dispute.setResolvedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
    }

    private String normalizeCurrency(String currency) {
        return currency == null ? null : currency.trim().toUpperCase();
    }

    private BigDecimal convertMinorToMajor(Long amountMinor) {
        if (amountMinor == null) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(amountMinor, 2);
    }

    private com.boot41.cardplatform.entity.dispute.DisputeReason mapReason(String stripeReason) {
        if (stripeReason == null || stripeReason.isBlank()) {
            return com.boot41.cardplatform.entity.dispute.DisputeReason.GENERAL;
        }
        try {
            return com.boot41.cardplatform.entity.dispute.DisputeReason.valueOf(stripeReason.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return com.boot41.cardplatform.entity.dispute.DisputeReason.GENERAL;
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JSON", ex);
        }
    }

    private <T> T fromJson(String value, Class<T> type) {
        try {
            return objectMapper.readValue(value, type);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to deserialize JSON", ex);
        }
    }
}
