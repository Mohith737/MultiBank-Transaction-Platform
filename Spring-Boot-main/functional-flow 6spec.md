# Functional Flow 6 Spec (Layered Monolith): Dispute Raise -> Evidence Submission -> Resolution Tracking

## 1. Goal
Implement Flow 6 in layered monolithic style:
- allow authenticated users to raise disputes against eligible transactions
- submit dispute evidence to Stripe Dispute API through controlled internal services
- track dispute lifecycle via Stripe webhook callbacks with idempotent processing

## 2. Architecture Context (Layered Monolith)
### Layers used for this flow
- `controller/dispute`: dispute creation, evidence submission, dispute status endpoints
- `service/dispute`: eligibility checks, dispute orchestration, Stripe evidence sync, lifecycle transitions
- `repository/dispute`: dispute and evidence persistence
- `entity/dispute`: dispute, evidence, status enums, audit fields
- `dto/dispute`: request/response contracts
- `integration/stripe/dispute`: Stripe dispute retrieve/update/submit adapters
- shared: `security`, `idempotency`, `outbox`, `webhook`, `exception`

### Layer rules
- Controllers delegate only to services.
- Dispute service is authoritative for ownership and state transition checks.
- Stripe callbacks are processed through webhook service with event dedupe before domain mutation.

## 3. In Scope
- User dispute raise against owned, eligible transaction
- Evidence draft/update submission mapped to Stripe dispute evidence fields
- Explicit submit action to Stripe dispute API
- Dispute status timeline retrieval for users
- Stripe webhook ingestion for dispute lifecycle updates
- Outbox event emission for dispute lifecycle events

## 4. Out of Scope
- Automated evidence generation using AI/OCR
- File storage pipeline for large binary attachments (v1 uses text/metadata evidence fields)
- Chargeback representment strategy optimization
- Admin arbitration tooling beyond status visibility

## 5. Functional Requirements
1. Expose authenticated endpoint to raise a dispute for a transaction owned by current user.
2. Enforce eligibility checks (for example: transaction status supports dispute, within network/processor window, not already terminally resolved).
3. Prevent duplicate active disputes for same transaction and reason where policy disallows duplicates.
4. Persist dispute record in `PENDING_EVIDENCE` (or equivalent initial state) with Stripe dispute reference when available.
5. Expose endpoint to upsert evidence fields (for example: product/service description, customer communication, refund policy disclosure, shipping details).
6. Expose explicit endpoint to submit evidence to Stripe dispute API (submit-for-review semantics).
7. Require idempotency for dispute raise and submit-evidence mutation endpoints.
8. Expose status/timeline endpoint for dispute tracking by user.
9. Consume Stripe webhook events for dispute lifecycle (`created`, `updated`, `closed`, `won`, `lost`, `warning_*` as applicable).
10. Webhook processing must verify Stripe signature and enforce event-id deduplication.
11. Webhook updates must map Stripe status transitions to internal status model and append lifecycle history.
12. Emit outbox events for key transitions (raised, evidence submitted, under review, won/lost/closed).
13. Ensure no sensitive card data (PAN/CVV) is persisted or logged in dispute flow.

## 6. Non-Functional Requirements
- Security: JWT + `ROLE_USER` for user dispute APIs; webhook endpoint signature-based auth
- Consistency: idempotent mutations and webhook handlers
- Auditability: immutable event/timeline records for dispute transitions
- Reliability: Stripe API/webhook failures retried with bounded backoff and dead-letter handling
- Observability: correlation ID, webhook processing latency, dispute transition metrics

## 7. Proposed API Contract

## 7.1 Raise Dispute
`POST /v1/user/disputes`

Headers:
- `Authorization: Bearer <jwt>`
- `Idempotency-Key` (required)

Request body:
```json
{
  "transactionId": "uuid",
  "reason": "FRAUDULENT",
  "amount": 120.50,
  "currency": "USD",
  "description": "Cardholder does not recognize this charge"
}
```

Success (`201 Created`):
```json
{
  "disputeId": "uuid",
  "transactionId": "uuid",
  "stripeDisputeId": "dp_xxx",
  "status": "PENDING_EVIDENCE",
  "reason": "FRAUDULENT",
  "amount": 120.50,
  "currency": "USD",
  "createdAt": "2026-03-04T12:40:00Z"
}
```

## 7.2 Upsert Evidence Draft
`PUT /v1/user/disputes/{disputeId}/evidence`

Headers:
- `Authorization: Bearer <jwt>`

Request body:
```json
{
  "productDescription": "Monthly subscription",
  "customerCommunication": "Customer contacted support on 2026-03-01",
  "refundPolicy": "No refund after 7 days",
  "shippingTrackingNumber": "TRK123456",
  "uncategorizedText": "Additional supporting context"
}
```

Success (`200 OK`):
```json
{
  "disputeId": "uuid",
  "status": "PENDING_EVIDENCE",
  "evidenceUpdatedAt": "2026-03-04T12:44:00Z"
}
```

## 7.3 Submit Evidence to Stripe
`POST /v1/user/disputes/{disputeId}/submit`

Headers:
- `Authorization: Bearer <jwt>`
- `Idempotency-Key` (required)

Success (`202 Accepted`):
```json
{
  "disputeId": "uuid",
  "stripeDisputeId": "dp_xxx",
  "status": "EVIDENCE_SUBMITTED",
  "submittedAt": "2026-03-04T12:45:30Z"
}
```

## 7.4 Resolution Tracking
`GET /v1/user/disputes/{disputeId}`

Success (`200 OK`):
```json
{
  "disputeId": "uuid",
  "transactionId": "uuid",
  "stripeDisputeId": "dp_xxx",
  "status": "UNDER_REVIEW",
  "reason": "FRAUDULENT",
  "amount": 120.50,
  "currency": "USD",
  "timeline": [
    {
      "status": "PENDING_EVIDENCE",
      "at": "2026-03-04T12:40:00Z"
    },
    {
      "status": "EVIDENCE_SUBMITTED",
      "at": "2026-03-04T12:45:30Z"
    },
    {
      "status": "UNDER_REVIEW",
      "at": "2026-03-04T12:47:10Z"
    }
  ]
}
```

## 7.5 Stripe Webhook Endpoint
`POST /v1/webhooks/stripe`

- Verify Stripe signature using configured webhook secret.
- Deduplicate by Stripe event id.
- Route dispute event types to dispute webhook handler.

## 8. Processing Flow (Layered)
1. User calls raise-dispute endpoint with transaction id and reason.
2. Service verifies JWT subject ownership of transaction and dispute eligibility rules.
3. Service creates internal dispute record and, where applicable, initializes Stripe dispute linkage.
4. User updates evidence draft through evidence endpoint.
5. On submit endpoint, service maps internal evidence to Stripe dispute evidence fields and calls Stripe adapter.
6. Service updates internal status to submitted and emits outbox event.
7. Stripe sends dispute lifecycle webhook events.
8. Webhook layer verifies signature + dedupe and delegates to dispute webhook service.
9. Dispute service maps Stripe state to internal state, appends timeline entry, persists, and emits outbox transition event.

## 9. Persistence (Flow 6)
Primary tables:
- `cp_disputes`
- `cp_dispute_evidence`
- `cp_webhook_events`
- `cp_idempotency_records`
- `cp_outbox_events`

Suggested `cp_disputes` fields:
- `id`, `user_id`, `transaction_id`, `stripe_dispute_id`
- `reason`, `amount`, `currency`, `status`
- `opened_at`, `submitted_at`, `resolved_at`, `resolution`
- `created_at`, `updated_at`, `version`

Suggested `cp_dispute_evidence` fields:
- `id`, `dispute_id`
- `product_description`, `customer_communication`, `refund_policy`
- `shipping_tracking_number`, `uncategorized_text`
- `submitted_to_stripe`, `last_submitted_at`
- `created_at`, `updated_at`

## 10. Events (Flow 6)
- `dispute.raised.v1`
- `dispute.evidence.updated.v1`
- `dispute.evidence.submitted.v1`
- `dispute.status.updated.v1`
- `dispute.resolved.won.v1`
- `dispute.resolved.lost.v1`

Event payload minimum:
- `eventId`, `eventType`, `disputeId`, `transactionId`, `userId`, `stripeDisputeId`, `status`, `occurredAt`, `correlationId`

## 11. Security & Compliance Constraints
1. Dispute APIs are authenticated and strictly user-scoped.
2. Webhook endpoint validates Stripe signature before payload processing.
3. PAN/CVV must never be stored/logged/exposed anywhere in dispute flow.
4. Evidence fields are validated/sanitized to prevent unsafe content persistence.
5. Idempotency is mandatory on write operations that can be retried by clients.

## 12. Acceptance Criteria
1. User can raise dispute only for owned and eligible transactions.
2. Duplicate/invalid dispute attempts are blocked with deterministic error response.
3. Evidence can be upserted and submitted to Stripe successfully.
4. Webhook callbacks update dispute status and timeline idempotently.
5. Terminal outcomes (`WON`/`LOST`/`CLOSED`) are reflected in user tracking endpoint.
6. Outbox events are persisted for lifecycle transitions.
7. No sensitive card data is persisted or logged.

## 13. Test Scenarios
- Raise dispute happy path with idempotent replay
- Raise dispute rejected for non-owned transaction
- Raise dispute rejected for ineligible transaction state/window
- Evidence upsert happy path and validation errors
- Submit evidence success and Stripe adapter failure/retry path
- Webhook signature invalid -> request rejected
- Webhook duplicate event id -> ignored without duplicate state mutation
- Webhook status transition mapping to internal timeline
- Terminal status handling (`WON`, `LOST`, `CLOSED`)
- Outbox event emission on raise, submit, and resolution transitions
