# Functional Flow 5 Spec (Layered Monolith): Spending Limit Configuration -> Threshold Enforcement -> Breach Alert

## 1. Goal
Implement Flow 5 in layered monolithic style:
- allow users (and optionally admins) to configure spending limits
- enforce per-transaction, daily, and monthly limits **before Stripe PaymentIntent creation**
- use Redis counters/keys for fast threshold checks and atomic updates
- produce breach outcomes and alert events when limits are exceeded

## 2. Architecture Context (Layered Monolith)
### Layers used for this flow
- `controller/limits`: configure/read limits endpoints
- `service/limits`: limit policy resolution, Redis counter logic, enforcement orchestration
- `repository/limits`: persistent limit configuration storage
- `entity/limits`: spending limit entities/enums
- `dto/limits`: request/response contracts
- shared integration points:
- `service/transaction`: invokes limit enforcement before Stripe authorization
- `integration/redis`: atomic counters, key TTL/rollover
- `outbox`: emits limit-breach and threshold events

### Layer rules
- Controllers delegate only to services.
- Transaction service calls limits service before any Stripe PaymentIntent call.
- Redis is authoritative for runtime counters; PostgreSQL is authoritative for configured policy.

## 3. In Scope
- User-level configurable limits: `perTransaction`, `daily`, `monthly`
- Currency-aware validation (single default account currency for v1)
- Atomic Redis-based pre-authorization check/increment pattern
- Enforcement integration in transaction initiation flow
- Breach response model and outbox events for alerting
- Counter reset strategy via key windowing/TTL (day/month)

## 4. Out of Scope
- Category/MCC-based limits
- Merchant-specific limits
- Family/shared-wallet aggregated limits
- Real-time notification channel delivery implementation (event emission only)

## 5. Functional Requirements
1. Provide authenticated endpoint to create/update user spending limits.
2. Support retrieval endpoint for current effective limits.
3. Validate limits: non-negative, currency-consistent, and logical ordering (`daily >= perTransaction`, `monthly >= daily`).
4. In `POST /v1/user/transactions/initiate`, enforce limit checks **before** Stripe PaymentIntent creation.
5. Enforcement order inside transaction flow:
- user/card ownership + eligibility checks
- fraud screening (existing Flow 3 behavior)
- spending limit enforcement (Flow 5)
- bank routing and Stripe authorization (only if allowed)
6. For `perTransaction` breach: reject immediately, do not increment daily/monthly counters.
7. For daily/monthly breach: reject and return deterministic breach reason; do not create Stripe PaymentIntent.
8. On allowed decision, atomically reserve/increment daily and monthly Redis counters for transaction amount.
9. If downstream authorization later fails, release/compensate reserved counters (or mark as reversible hold and expire safely).
10. Emit outbox events for limit breaches and near-threshold signals.
11. Enforce idempotency for limit mutation endpoint and preserve existing transaction idempotency behavior.

## 6. Non-Functional Requirements
- Security: JWT + `ROLE_USER` for self-service APIs; strict user scoping
- Safety: never expose PAN/CVV in any limits context
- Performance: Redis enforcement path should be low-latency and constant-time per request
- Consistency: atomic scripts/operations to avoid race conditions under concurrent transactions
- Observability: metrics for allow/deny counts, breach type, Redis latency, compensation outcomes

## 7. Proposed API Contract

## 7.1 Configure Spending Limits
`PUT /v1/user/limits/spending`

Headers:
- `Authorization: Bearer <jwt>`
- `Idempotency-Key` (required)

Request body:
```json
{
  "currency": "USD",
  "perTransactionLimit": 5000.00,
  "dailyLimit": 12000.00,
  "monthlyLimit": 100000.00,
  "enabled": true
}
```

Success (`200 OK`):
```json
{
  "userId": "uuid",
  "currency": "USD",
  "perTransactionLimit": 5000.00,
  "dailyLimit": 12000.00,
  "monthlyLimit": 100000.00,
  "enabled": true,
  "updatedAt": "2026-03-04T08:10:00Z"
}
```

## 7.2 Get Effective Spending Limits
`GET /v1/user/limits/spending`

Success (`200 OK`):
```json
{
  "userId": "uuid",
  "currency": "USD",
  "perTransactionLimit": 5000.00,
  "dailyLimit": 12000.00,
  "monthlyLimit": 100000.00,
  "enabled": true,
  "usage": {
    "dailySpent": 2200.00,
    "monthlySpent": 7400.00
  }
}
```

## 7.3 Enforcement Result in Transaction Initiation
Existing endpoint: `POST /v1/user/transactions/initiate`

Limit breach example (`409 Conflict`):
```json
{
  "code": "SPENDING_LIMIT_BREACH",
  "breachType": "DAILY_LIMIT",
  "message": "Daily spending limit exceeded",
  "allowed": false
}
```

## 8. Redis Counter Design (Runtime)
Key pattern (example):
- `limit:daily:{userId}:{yyyyMMdd}`
- `limit:monthly:{userId}:{yyyyMM}`

Runtime behavior:
1. Load effective policy from cache/DB.
2. Validate per-transaction threshold.
3. Atomically evaluate and increment daily/monthly counters (Lua or transactional primitive).
4. Set/refresh TTL aligned with period boundaries.
5. Return allow/deny + breach dimension.

## 9. Persistence (Flow 5)
Primary table additions/use:
- `cp_spending_limits`
- `cp_idempotency_records`
- `cp_outbox_events`

Suggested `cp_spending_limits` fields:
- `id`, `user_id`, `currency`
- `per_transaction_limit`, `daily_limit`, `monthly_limit`, `enabled`
- `version`, `created_at`, `updated_at`

## 10. Events (Flow 5)
- `limits.config.updated.v1`
- `transaction.limit.breached.v1`
- `transaction.limit.threshold.near.v1` (optional, e.g., >=80%)

Event payload minimum:
- `eventId`, `eventType`, `userId`, `transactionId` (if present), `breachType`, `amount`, `currency`, `occurredAt`, `correlationId`

## 11. Security & Compliance Constraints
1. All limits APIs are authenticated and user-scoped.
2. No sensitive card data is stored/logged/exposed.
3. Enforcement must happen pre-Stripe for denied transactions.
4. Idempotency keys are mandatory for mutation endpoints.
5. Auditability: limit configuration changes are traceable with actor + timestamp.

## 12. Acceptance Criteria
1. User can configure and read spending limits successfully.
2. Per-transaction breaches are blocked before Stripe call.
3. Daily/monthly breaches are blocked before Stripe call.
4. Allowed transactions increment counters atomically and safely under concurrency.
5. Counter compensation/reversal is correct for downstream failed authorization paths.
6. Breach events are persisted to outbox.
7. Existing Flow 3 fraud-gate behavior remains intact and executes before Stripe.

## 13. Test Scenarios
- Configure limits happy path + idempotent replay
- Invalid limits validation (`monthly < daily`, negative amount, currency mismatch)
- Per-transaction breach blocks pre-Stripe path
- Daily breach blocks pre-Stripe path
- Monthly breach blocks pre-Stripe path
- Concurrent transaction attempts near threshold (atomicity/race safety)
- Downstream authorization failure compensation correctness
- Disabled limits mode behavior
- Outbox event emission for breach and config update
- Transaction idempotency + limit counters interaction
