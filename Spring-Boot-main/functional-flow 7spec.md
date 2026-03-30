# Functional Flow 7 Spec (Layered Monolith): Reward Points Engine -> Earn on Transaction -> Redemption Checkout

## 1. Goal
Implement Flow 7 in layered monolithic style:
- calculate and award reward points from Stripe webhook-backed successful transaction events
- apply reward earning rules based on card tier and MCC
- support redemption checkout with atomic Redis-backed point reservation/deduction

## 2. Architecture Context (Layered Monolith)
### Layers used for this flow
- `controller/rewards`: reward balance, earn history, redemption checkout endpoints
- `service/rewards`: earn rule evaluation, ledger writes, redemption orchestration
- `repository/rewards`: reward rules, ledger, and redemption persistence
- `entity/rewards`: reward rule, ledger entry, redemption, status enums
- `dto/rewards`: request/response contracts
- `integration/stripe/rewards`: Stripe event mapping utilities (via webhook pipeline)
- shared: `security`, `idempotency`, `outbox`, `webhook`, `exception`, `redis`

### Layer rules
- Controllers delegate only to services.
- Rewards service is authoritative for points computation and redemption eligibility.
- Stripe webhook processing must verify signature and dedupe event id before any reward mutation.
- Redemption point deduction must be atomic under concurrency using Redis guard/transaction semantics.

## 3. In Scope
- Earn points on eligible successful payment events received from Stripe webhook flow
- Rule-driven earn multipliers by card tier and MCC category
- User reward balance retrieval and reward ledger history
- Reward redemption checkout API with idempotency and atomic balance deduction
- Outbox event emission for earn and redemption lifecycle

## 4. Out of Scope
- Cross-program coalition rewards
- Manual/admin retrospective point correction UI
- Expiry campaign engine and bonus promo scheduler
- External loyalty partner settlement

## 5. Functional Requirements
1. Consume Stripe webhook success events (for example PaymentIntent/Charge success as mapped in existing webhook module) for reward earning.
2. Enforce webhook signature validation and event-id deduplication before reward processing.
3. Resolve user/card/transaction context safely from internal transaction linkage.
4. Compute points using configured reward rule set by card tier and MCC.
5. Persist immutable reward ledger earn entries with source references (`transactionId`, `stripeEventId`).
6. Ensure earn processing is idempotent per source transaction/event.
7. Expose authenticated endpoint to fetch current reward points balance.
8. Expose authenticated endpoint to fetch reward ledger (earn/redeem history) with pagination.
9. Expose authenticated redemption checkout endpoint requiring `Idempotency-Key`.
10. Redemption flow must atomically validate available balance and deduct points using Redis lock/script/CAS strategy.
11. Persist redemption record and matching ledger debit entry in system of record after successful atomic reserve/deduct.
12. If downstream checkout step fails, apply compensating restore/unreserve strategy and record failure state.
13. Emit outbox events for earn success, redemption requested, redemption completed, redemption failed/reversed.
14. Never store or log PAN/CVV; reward flow must operate on tokenized/internal identifiers only.

## 6. Non-Functional Requirements
- Security: JWT + `ROLE_USER` for user reward APIs; Stripe signature auth for webhook ingress
- Consistency: exactly-once effect for earning via webhook dedupe + idempotent service logic
- Concurrency safety: no double-spend of points during simultaneous redemption attempts
- Auditability: immutable reward ledger entries for every balance mutation
- Observability: metrics for earn latency, redemption contention/failure rate, webhook processing lag

## 7. Proposed API Contract

## 7.1 Get Reward Balance
`GET /v1/user/rewards/balance`

Headers:
- `Authorization: Bearer <jwt>`

Success (`200 OK`):
```json
{
  "userId": "uuid",
  "availablePoints": 1240,
  "pendingPoints": 0,
  "lastUpdatedAt": "2026-03-05T11:00:00Z"
}
```

## 7.2 Reward Ledger History
`GET /v1/user/rewards/ledger?page=0&size=20`

Headers:
- `Authorization: Bearer <jwt>`

Success (`200 OK`):
```json
{
  "content": [
    {
      "entryId": "uuid",
      "type": "EARN",
      "points": 85,
      "referenceType": "TRANSACTION",
      "referenceId": "uuid",
      "description": "Earned on grocery transaction",
      "createdAt": "2026-03-05T10:40:00Z"
    },
    {
      "entryId": "uuid",
      "type": "REDEEM",
      "points": -200,
      "referenceType": "REDEMPTION",
      "referenceId": "uuid",
      "description": "Redemption checkout",
      "createdAt": "2026-03-05T10:55:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 2
}
```

## 7.3 Redemption Checkout
`POST /v1/user/rewards/redeem`

Headers:
- `Authorization: Bearer <jwt>`
- `Idempotency-Key` (required)

Request body:
```json
{
  "points": 200,
  "checkoutReference": "order-8f3a1",
  "description": "Apply points on checkout"
}
```

Success (`202 Accepted`):
```json
{
  "redemptionId": "uuid",
  "status": "COMPLETED",
  "pointsDebited": 200,
  "remainingPoints": 1040,
  "processedAt": "2026-03-05T11:02:10Z"
}
```

Failure (`409 Conflict`):
```json
{
  "code": "INSUFFICIENT_REWARD_POINTS",
  "message": "Available points are lower than requested redemption points"
}
```

## 7.4 Stripe Webhook Endpoint (Earn Source)
`POST /v1/webhooks/stripe`

- Verify Stripe signature from raw request body.
- Deduplicate by Stripe `event.id`.
- For successful payment events, invoke rewards earn service.

## 8. Processing Flow (Layered)
1. Stripe sends successful payment webhook event to `/v1/webhooks/stripe`.
2. Webhook module verifies signature and checks dedupe store (`cp_webhook_events`).
3. Transaction linkage is resolved to internal user/card/transaction context.
4. Rewards service evaluates active earn rules by card tier and MCC.
5. Earn points are calculated and persisted as immutable ledger credit.
6. User calls redemption endpoint with points and checkout reference.
7. Rewards service enforces idempotency and acquires Redis atomic guard for user balance mutation.
8. If sufficient points, service deducts/reserves points atomically and persists redemption + ledger debit.
9. On downstream failure, service reverts reserved points via compensating action and marks redemption failed/reversed.
10. Outbox events are emitted for earn/redemption lifecycle transitions.

## 9. Persistence (Flow 7)
Primary tables:
- `cp_reward_rules`
- `cp_reward_ledger`
- `cp_reward_redemptions`
- `cp_webhook_events`
- `cp_idempotency_records`
- `cp_outbox_events`

Suggested `cp_reward_rules` fields:
- `id`, `card_tier`, `mcc`, `points_per_unit`, `rounding_strategy`
- `min_amount`, `max_cap_points`, `active`
- `created_at`, `updated_at`

Suggested `cp_reward_ledger` fields:
- `id`, `user_id`, `entry_type` (`EARN`/`REDEEM`/`REVERSAL`)
- `points_delta`, `balance_after`, `reference_type`, `reference_id`
- `stripe_event_id`, `transaction_id`, `description`
- `created_at`

Suggested `cp_reward_redemptions` fields:
- `id`, `user_id`, `checkout_reference`, `points_requested`, `points_applied`
- `status` (`REQUESTED`/`COMPLETED`/`FAILED`/`REVERSED`)
- `failure_reason`, `idempotency_key`
- `created_at`, `updated_at`, `completed_at`

## 10. Events (Flow 7)
- `rewards.earned.v1`
- `rewards.redemption.requested.v1`
- `rewards.redemption.completed.v1`
- `rewards.redemption.failed.v1`
- `rewards.redemption.reversed.v1`

Event payload minimum:
- `eventId`, `eventType`, `userId`, `points`, `balanceAfter`, `referenceType`, `referenceId`, `occurredAt`, `correlationId`

## 11. Security & Compliance Constraints
1. Reward APIs are authenticated and strictly user-scoped.
2. Stripe webhook path requires signature validation + event dedupe before domain writes.
3. Idempotency is mandatory for redemption mutation endpoint.
4. PAN/CVV must never be persisted, logged, or emitted in events.
5. Reward rule changes must be auditable and bounded by admin RBAC in future flow integration.
