# Functional Flow 3 Spec (Layered Monolith): Transaction Initiation -> Multi-Bank Routing -> Authorization Request

## 1. Goal
Implement Flow 3 in layered monolithic style:
- initiate a user card transaction
- run fraud screening before authorization
- select bank route using configured multi-bank routing rules
- create (and optionally confirm) Stripe PaymentIntent for authorization

## 2. Architecture Context (Layered Monolith)
### Layers used for this flow
- `controller/transaction`: transaction initiation endpoint(s)
- `service/transaction`: orchestration for validation, fraud check, routing, Stripe authorization, persistence, outbox
- `repository/transaction`: transaction attempt and routing-related persistence
- `entity/transaction`: transaction, attempt, routing metadata
- `dto/transaction`: request/response payloads
- `integration/stripe/transaction`: PaymentIntent create/confirm flow
- `service/fraud` or `integration/fraud`: fraud decisioning adapter for pre-auth checks
- shared: `idempotency`, `outbox`, `security`, `exception`

### Layer rules
- Controller calls service only.
- Transaction service coordinates repository + fraud + routing + Stripe + idempotency + outbox.
- Repository handles persistence only.

## 3. In Scope
- Authenticated user transaction initiation API
- Mutation idempotency handling (`Idempotency-Key`)
- Pre-authorization fraud screening (allow/review/block decision)
- Multi-bank route resolution using bank-partner routing rules
- Stripe PaymentIntent creation for selected route and authorization request
- Transaction + attempt state persistence and outbox event emission

## 4. Out of Scope
- Full dispute lifecycle
- Reward points accrual
- Statement export and advanced ledger search
- Admin bank/routing rule management APIs (assume rules already configured)
- OTP hold/manual review workflow implementation details beyond fraud decision contract

## 5. Functional Requirements
1. Accept transaction initiation for authenticated `ACTIVE` user with linked active card.
2. Require `Idempotency-Key` on transaction creation endpoint.
3. Validate request payload (amount, currency, card reference, merchant metadata).
4. Validate user/card ownership and card eligibility for authorization.
5. Run fraud screening before any Stripe authorization attempt.
6. If fraud decision is `BLOCK`, reject transaction and do not create PaymentIntent.
7. If fraud decision is `REVIEW`, persist flagged state and return review response (no immediate PaymentIntent authorization unless policy says otherwise).
8. If fraud decision is `ALLOW`, resolve route via multi-bank routing rules.
9. Routing decision should consider at least: BIN/network, currency, amount bands, bank-partner availability/priority.
10. Create Stripe PaymentIntent with idempotent Stripe request key and route metadata.
11. Persist transaction and transaction attempt with statuses aligned to authorization outcome.
12. Emit outbox events for initiated, blocked/flagged, and authorized/failed outcomes.
13. Ensure idempotent replay returns original response and avoids duplicate PaymentIntent creation.

## 6. Non-Functional Requirements
- Security: RBAC/JWT enforcement, no sensitive card data in logs/events
- Reliability: strict idempotency for platform endpoint + Stripe API calls
- Consistency: transactional writes for internal state transitions and outbox records
- Observability: correlation ID, decision logs (fraud + routing), external call latency metrics

## 7. Proposed API Contract

## 7.1 Initiate Transaction
`POST /v1/user/transactions/initiate`

Headers:
- `Authorization: Bearer <jwt>` (required)
- `Idempotency-Key` (required)

Request body:
```json
{
  "cardId": "uuid",
  "amount": 125.50,
  "currency": "USD",
  "merchant": {
    "name": "Acme Store",
    "mcc": "5411",
    "countryCode": "US"
  },
  "captureMethod": "AUTOMATIC"
}
```

Success (`202 Accepted` for async authorization orchestration or `201 Created` for sync create):
```json
{
  "transactionId": "uuid",
  "status": "AUTHORIZATION_IN_PROGRESS",
  "fraudDecision": "ALLOW",
  "routing": {
    "bankPartnerCode": "BANK_US_EAST_01",
    "reason": "bin_priority_rule"
  },
  "stripePaymentIntentId": "pi_xxx",
  "clientSecret": "pi_xxx_secret_xxx"
}
```

Fraud blocked (`422 Unprocessable Entity` or business `403` based on error model):
```json
{
  "transactionId": "uuid",
  "status": "BLOCKED",
  "fraudDecision": "BLOCK",
  "reason": "velocity_limit_exceeded"
}
```

Fraud review (`202 Accepted`):
```json
{
  "transactionId": "uuid",
  "status": "FLAGGED_REVIEW",
  "fraudDecision": "REVIEW",
  "reason": "geo_anomaly_detected"
}
```

Error codes:
- `400` validation error
- `401` unauthorized
- `403` inactive user or ineligible card/action
- `404` card not found for user
- `409` idempotency key conflict
- `422` fraud blocked or routing not possible
- `502` Stripe upstream failure

## 8. Processing Flow (Layered)
1. Controller validates auth/header/body and forwards request to transaction service.
2. Service validates idempotency key and user/card eligibility.
3. Service creates initial transaction attempt in `INITIATED` state.
4. Service invokes fraud screening with transaction context.
5. If `BLOCK`, transaction transitions to `BLOCKED`; outbox event emitted; return blocked response.
6. If `REVIEW`, transaction transitions to `FLAGGED_REVIEW`; outbox event emitted; return review response.
7. If `ALLOW`, service resolves bank route using active partner/routing rules.
8. Service calls Stripe integration to create PaymentIntent with route + correlation metadata.
9. Service updates transaction state (`AUTHORIZATION_IN_PROGRESS`, `AUTHORIZED`, or `AUTH_FAILED` as per current sync/async handling).
10. Service writes outbox event(s) and stores idempotency response snapshot.

## 9. Persistence (Flow 3)
Primary tables (existing/new as per migration plan):
- `cp_transactions`
- `cp_transaction_attempts`
- `cp_transaction_metadata` (optional for routing/fraud detail)
- `cp_idempotency_records`
- `cp_outbox_events`
- optional cross-flow reference: `cp_cards`, `cp_bank_partners`, `cp_bin_rules`

Suggested transaction attributes:
- `id`, `user_id`, `card_id`
- `amount`, `currency`, `merchant_name`, `merchant_mcc`, `merchant_country`
- `status` (`INITIATED`, `FLAGGED_REVIEW`, `BLOCKED`, `AUTHORIZATION_IN_PROGRESS`, `AUTHORIZED`, `AUTH_FAILED`)
- `fraud_decision`, `fraud_reason_code`
- `bank_partner_id`, `routing_reason`
- `stripe_payment_intent_id`
- audit columns (`created_at`, `updated_at`)

## 10. Events (Flow 3)
- `transaction.initiated.v1`
- `transaction.fraud.blocked.v1`
- `transaction.fraud.flagged.v1`
- `transaction.route.selected.v1`
- `transaction.authorization.requested.v1`
- `transaction.authorized.v1`
- `transaction.authorization.failed.v1`

## 11. Security & Compliance Constraints
1. Never store or log PAN/CVV; use tokenized card references only.
2. Verify authenticated user owns the `cardId` used in request.
3. Propagate correlation ID to fraud and Stripe integration boundaries.
4. Idempotency keys must be scoped to endpoint + principal to prevent cross-user replay.

## 12. Acceptance Criteria
1. Allowed transaction runs fraud screening, selects route, and creates Stripe PaymentIntent.
2. Blocked fraud decision returns blocked response and does not create PaymentIntent.
3. Review fraud decision records flagged state with no duplicate authorization.
4. Same idempotency key replay returns same response and no duplicate Stripe PaymentIntent.
5. Routing failure returns business error and preserves auditable failure state.
6. Outbox events are written for each terminal/intermediate decision path.

## 13. Test Scenarios
- Happy path: `ALLOW` fraud -> route selected -> PaymentIntent created
- Fraud blocked path: no Stripe call, transaction `BLOCKED`
- Fraud review path: transaction `FLAGGED_REVIEW`, no authorization side effect
- Idempotency replay on same key/request for allowed path
- Idempotency conflict on same key with different payload
- Routing rule miss/fallback behavior and error mapping
- Stripe PaymentIntent failure mapping + state/outbox consistency
- Ownership check: user cannot initiate with another user’s card
