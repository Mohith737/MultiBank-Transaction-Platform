# Functional Flow 2 Spec (Layered Monolith): Card Linking -> Bank Validation -> Encrypted Card Storage

## 1. Goal
Implement Flow 2 in layered monolithic style:
- link a user card securely using Stripe PaymentMethod
- validate issuer bank using BIN-based partner rules
- persist only encrypted/tokenized card references (never PAN/CVV)
- use pre-created unique Stripe `pm_xxx` per user/test flow (backend does not accept raw PAN/CVV)

## 2. Architecture Context (Layered Monolith)
### Layers used for this flow
- `controller/card`: card-linking endpoint(s)
- `service/card`: orchestration for validation, Stripe, persistence, idempotency, outbox
- `repository/card`: card/bin/bank-partner persistence
- `entity/card`: card, bank partner, bin rules
- `dto/card`: request/response payloads
- `integration/stripe/card`: PaymentMethod create/attach workflow
- shared: `idempotency`, `outbox`, `security`, `exception`

### Layer rules
- Controller calls service only.
- Service coordinates repository + integration + idempotency + outbox.
- Repository handles persistence only.

## 3. In Scope
- User card linking API for authenticated users
- Attach existing Stripe PaymentMethod to existing Stripe customer
- Strict BIN and bank partner validation from client-provided BIN (6-8 digits)
- Encrypted/tokenized card persistence
- Idempotency for card-link mutation
- Outbox event emission for card-linked lifecycle

## 4. Out of Scope
- Transaction authorization/routing
- Spending limits checks
- Disputes/rewards/admin/notification/fraud/AI logic
- Full card network tokenization beyond Stripe PaymentMethod path

## 5. Functional Requirements
1. Accept card-link request for an authenticated active user.
2. Require `Idempotency-Key` on mutation endpoint.
3. Validate request schema (`stripePaymentMethodId`, `bin`, `setAsDefault`).
4. Validate BIN format (6-8 digits) and use it for bank-partner rule matching.
5. Validate BIN against active partner rules (`cp_bin_rules` + `cp_bank_partners`).
6. Reject unsupported or blocked BIN with clear business error.
7. Retrieve existing Stripe PaymentMethod via Stripe API.
8. Attach PaymentMethod to user’s Stripe customer profile if not already attached.
9. Persist only safe card metadata + encrypted/tokenized references:
   - Stripe `paymentMethodId`
   - masked last4, brand, expMonth, expYear, fingerprint/issuer metadata (if available)
   - resolved bank partner reference
10. Never store raw PAN/CVV in DB/logs/events.
11. Emit outbox event on successful card link.
12. Ensure idempotent replay returns prior successful response without duplicate Stripe side effects.

## 6. Non-Functional Requirements
- Security: no PAN/CVV persistence, PII-safe logs, strict validation
- Reliability: idempotent writes + safe retries for Stripe operations
- Consistency: transactional DB writes for card + outbox
- Observability: correlation ID, failure reason metrics, audit-friendly status transitions

## 7. Proposed API Contract

## 7.1 Link Card
`POST /v1/user/cards/link`

Headers:
- `Authorization: Bearer <jwt>` (required)
- `Idempotency-Key` (required)

Request body:
```json
{
  "stripePaymentMethodId": "pm_card_visa",
  "bin": "424242",
  "setAsDefault": true
}
```

Success (`201 Created`):
```json
{
  "cardId": "uuid",
  "status": "LINKED",
  "bankPartnerCode": "CHASE_US",
  "brand": "VISA",
  "last4": "4242",
  "expMonth": 12,
  "expYear": 2030,
  "stripePaymentMethodId": "pm_xxx",
  "message": "Card linked successfully."
}
```

Error codes:
- `400` validation error
- `401` unauthorized
- `403` user not active/eligible
- `404` user profile or Stripe customer missing
- `409` idempotency conflict or duplicate active card fingerprint
- `422` BIN not supported by configured bank partners
- `502` Stripe upstream failure

## 8. Processing Flow (Layered)
1. Controller validates headers/body and forwards to card service.
2. Service validates user state (`ACTIVE`) and checks idempotency key.
3. Service validates request BIN and resolves eligible bank partner rule.
4. Service retrieves Stripe PaymentMethod and attaches to Stripe customer.
5. Service persists card record with tokenized/encrypted-safe fields only.
6. Service writes outbox event (e.g., `card.linked.v1`).
7. Service stores idempotency response and returns created card summary.

## 9. Persistence (Flow 2)
Primary tables:
- `cp_cards`
- `cp_bank_partners`
- `cp_bin_rules`
- `cp_idempotency_records`
- `cp_outbox_events`

Suggested `cp_cards` attributes:
- `id`, `user_id`, `bank_partner_id`
- `stripe_payment_method_id` (unique)
- `card_brand`, `last4`, `exp_month`, `exp_year`
- `card_fingerprint` (if provided by Stripe, unique per user scope)
- `status` (`LINKED`, `INACTIVE`, `REMOVED`)
- audit columns (`created_at`, `updated_at`)

## 10. Events (Flow 2)
- `card.linked.v1`
- optional future: `card.link.failed.v1`, `card.default.changed.v1`

## 11. Security & Compliance Constraints
1. PAN/CVV must be used only transiently for Stripe API call.
2. PAN/CVV must not be persisted, logged, cached, or emitted to events.
3. Sensitive fields must be masked in error traces.
4. Web/API logs must include correlation id, not raw card data.

## 12. Acceptance Criteria
1. Valid supported card links successfully and returns `201`.
2. Unsupported BIN returns `422` and does not call/persist Stripe success state.
3. Only tokenized card references and masked metadata are stored.
4. Same idempotency key replays without duplicate card creation.
5. Stripe failure maps to controlled error and no partial inconsistent writes.
6. Outbox `card.linked.v1` exists for successful link.

## 13. Test Scenarios
- Happy path: active user + supported BIN + Stripe success
- BIN rejection path (`422`) before final persistence
- Idempotency replay on same key/request
- Idempotency key conflict on payload mismatch
- Stripe create/attach failure rollback behavior
- Ensure no PAN/CVV in DB records, logs, or outbox payloads
- Duplicate/fingerprint handling for already-linked card
