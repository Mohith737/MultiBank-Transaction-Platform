# Functional Flow 1 Spec (Layered Monolithic): User Registration -> KYC Verification -> Account Activation

## 1. Goal
Implement Flow 1 in layered monolithic style:
- user registration
- Stripe customer creation
- async KYC verification (mocked provider)
- account activation on approved callback

## 2. Architecture Context (Layered Monolith)
### Layers used for this flow
- `controller`: onboarding endpoints
- `service`: registration and callback orchestration
- `repository`: user/kyc/webhook persistence
- `entity`: user/kyc/idempotency/outbox/webhook entities
- `dto`: request/response payloads
- `integration`: Stripe + KYC adapters
- `idempotency`, `outbox`, `security`, `exception`: shared cross-cutting services

### Layer rules
- Controller calls service only.
- Service coordinates repository/integration/outbox/idempotency.
- Repository only handles persistence.

## 3. In Scope
- `POST /v1/users/register`
- Stripe customer creation at registration
- create `PENDING` KYC case
- async mocked KYC callback (always `APPROVED`)
- `POST /v1/kyc/callback`
- user activation on KYC approval
- idempotency + signature verification + audit rows + outbox events

## 4. Out of Scope
- Card linking
- Transactions
- Limits
- Disputes
- Rewards
- Admin/Notifications/Fraud/AI flows

## 5. Functional Requirements
1. Register user with required fields and validation.
2. Reject duplicate email/phone.
3. Hash password securely (no plaintext storage).
4. Create Stripe customer and persist `stripeCustomerId`.
5. Persist KYC case with initial `PENDING`.
6. Complete register request asynchronously (do not block for KYC decision).
7. Process callback and set KYC status to `APPROVED` in this milestone.
8. Transition user `PENDING_KYC -> ACTIVE` on approved callback.
9. Enforce idempotency for register and callback.
10. Enforce webhook signature verification.

## 6. Non-Functional Requirements
- Reliability: idempotent mutations + outbox events
- Security: webhook signature validation, PII-safe logs
- Consistency: transactional writes for core state changes
- Observability: correlation ID and lifecycle logs

## 7. API Contracts

## 7.1 Register User
`POST /v1/users/register`

Headers:
- `Idempotency-Key` (required)

Request body:
```json
{
  "fullName": "Jane Doe",
  "email": "jane@example.com",
  "phone": "+15551234567",
  "password": "see .env file",
  "dateOfBirth": "1996-08-11",
  "countryCode": "US",
  "address": {
    "line1": "221B Baker Street",
    "city": "New York",
    "state": "NY",
    "postalCode": "10001"
  }
}
```

Success (`202 Accepted`):
```json
{
  "userId": "uuid",
  "status": "PENDING_KYC",
  "kycStatus": "PENDING",
  "stripeCustomerId": "cus_xxx",
  "message": "Registration accepted. KYC verification in progress."
}
```

Error codes:
- `400` validation error
- `409` duplicate or idempotency conflict
- `502` upstream Stripe failure

## 7.2 KYC Callback
`POST /v1/kyc/callback`

Headers:
- `X-Event-Id` (required)
- `X-KYC-Signature` (required)

Request body:
```json
{
  "providerRefId": "kyc_ref_123",
  "userExternalId": "uuid",
  "status": "APPROVED",
  "riskScore": 12,
  "reason": null,
  "eventTime": "2026-03-01T10:12:43Z"
}
```

Success (`200 OK`):
```json
{
  "accepted": true
}
```

Error codes:
- `401` invalid signature
- `404` unknown user/case
- `409` callback event conflict

## 8. Processing Flow (Layered)
1. Controller receives register request.
2. Service checks idempotency + validates uniqueness.
3. Service calls Stripe integration to create customer.
4. Service persists user (`PENDING_KYC`) and kyc case (`PENDING`).
5. Service writes outbox events (`user.registered`, `kyc.submitted`).
6. Service triggers async mock KYC integration.
7. Mock integration sends callback payload (approved).
8. Callback controller verifies signature using **raw request body** and forwards to service.
9. Service dedupes by `X-Event-Id`, updates KYC/user states, writes outbox events.

## 9. Persistence (Flow 1)
- `cp_users`
- `cp_kyc_cases`
- `cp_idempotency_records`
- `cp_webhook_events`
- `cp_outbox_events`

## 10. Events (Flow 1)
- `user.registered.v1`
- `kyc.submitted.v1`
- `kyc.approved.v1`
- `user.activated.v1`

## 11. Acceptance Criteria
1. Register returns `202` and user starts as `PENDING_KYC`.
2. Stripe customer ID is persisted.
3. Async callback activates user (`ACTIVE`).
4. Duplicate callbacks do not double-process.
5. Invalid signature is rejected (`401`).
6. Duplicate email/phone fails (`409`).

## 12. Test Scenarios
- Happy path: register -> async callback -> active
- Register idempotency replay behavior
- Duplicate register conflict
- Callback signature success/failure
- Callback dedupe with repeated `X-Event-Id`

## 13. Mocking Assumption (Current Milestone)
- KYC provider remains asynchronous but always returns approved (`APPROVED/true`).
- `REJECTED` and `REVIEW` paths remain reserved for later real-provider integration.


