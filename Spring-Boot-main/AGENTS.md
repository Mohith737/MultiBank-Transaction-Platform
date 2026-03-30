# AGENTS.md

## Project Identity
- Project: Multi-Bank Transaction Platform.
- Active backend module: `MultiBank-Transaction-Platform/`.
- Tech stack: Spring Boot 3, Java 17, Maven, PostgreSQL, Redis, Stripe.
- Architecture style: Layered Monolith with feature/domain sub-packages.

## Current Implemented Functional Flows
1. Flow 1: User Registration -> KYC Verification (async mocked callback) -> Account Activation
2. Flow 2: Card Linking -> Bank Validation -> Encrypted Card Storage
3. Flow 3: Transaction Initiation -> Fraud Screening -> Multi-Bank Routing -> Stripe Authorization (PaymentIntent)
4. Flow 4: Ledger History -> Filter/Search -> Async Statement Export (CSV)
5. Flow 5: User Spending Limits -> Idempotent Upsert -> Pre-authorization Limit Enforcement
6. Flow 6: Rewards Earn (event-driven) -> Balance/Ledger -> Redemption
7. Flow 7: Dispute Raise -> Evidence Draft/Submit -> Stripe Webhook Lifecycle Sync

## Implemented Behavior (Authoritative)

### Flow 1 APIs
1. `POST /v1/users/register`
- Validates payload + `Idempotency-Key`.
- Creates Stripe customer.
- Persists user in `PENDING_KYC`.
- Persists KYC case in `PENDING`.
- Emits outbox events:
  - `user.registered.v1`
  - `kyc.submitted.v1`
- Triggers async mocked KYC provider callback.

2. `POST /v1/kyc/callback`
- Validates HMAC SHA-256 signature from `X-KYC-Signature`.
- Enforces webhook idempotency on `X-Event-Id`.
- Updates KYC case status/risk.
- On `APPROVED`, activates user and emits:
  - `kyc.approved.v1`
  - `user.activated.v1`

### Flow 2 API
3. `POST /v1/user/cards/link`
- Requires JWT (`ROLE_USER`) and `Idempotency-Key`.
- Validates BIN via configured active bank partner/bin rules.
- Retrieves + attaches Stripe PaymentMethod to user Stripe customer.
- Persists encrypted/tokenized card references only (no PAN/CVV storage).
- Emits outbox event:
  - `card.linked.v1`

### Flow 3 API
4. `POST /v1/user/transactions/initiate`
- Requires JWT (`ROLE_USER`) and `Idempotency-Key`.
- Enforces user/card ownership and eligibility checks.
- Runs fraud screening before Stripe call:
  - `BLOCK` -> returns blocked outcome; no Stripe call.
  - `REVIEW` -> returns flagged review outcome; no Stripe call.
  - `ALLOW` -> continues.
- Resolves bank routing decision.
- Creates/confirms Stripe PaymentIntent for authorization.
- Persists transaction + transaction attempt.
- Emits outbox events:
  - `transaction.initiated.v1`
  - `transaction.fraud.blocked.v1`
  - `transaction.fraud.flagged.v1`
  - `transaction.route.selected.v1`
  - `transaction.authorization.requested.v1`
  - `transaction.authorized.v1`
  - `transaction.authorization.failed.v1`

### Flow 4 APIs
5. `GET /v1/user/transactions/history`
- Requires JWT (`ROLE_USER`).
- Supports paging and filters (date range, status, amount, currency, card, search query).

6. `POST /v1/user/transactions/statements/exports`
- Requires JWT (`ROLE_USER`) and `Idempotency-Key`.
- Creates async statement export job and returns `202 Accepted`.

7. `GET /v1/user/transactions/statements/exports/{exportId}`
8. `GET /v1/user/transactions/statements/exports/{exportId}/download?token=...`
- Requires JWT (`ROLE_USER`).
- Status + short-lived tokenized download for completed CSV export.

### Flow 5 APIs
9. `PUT /v1/user/limits/spending`
- Requires JWT (`ROLE_USER`) and `Idempotency-Key`.
- Upserts per-user spending limits.

10. `GET /v1/user/limits/spending?currency=USD`
- Requires JWT (`ROLE_USER`).
- Returns effective limits and usage snapshot.

### Flow 6 APIs
11. `GET /v1/user/rewards/balance`
12. `GET /v1/user/rewards/ledger`
13. `POST /v1/user/rewards/redeem`
- Requires JWT (`ROLE_USER`).
- Redemption endpoint requires `Idempotency-Key` and returns `202 Accepted`.

### Flow 7 APIs
14. `POST /v1/user/disputes`
15. `PUT /v1/user/disputes/{disputeId}/evidence`
16. `POST /v1/user/disputes/{disputeId}/submit`
17. `GET /v1/user/disputes/{disputeId}`
- Requires JWT (`ROLE_USER`).
- Raise and submit endpoints are idempotent via `Idempotency-Key`.

18. `POST /v1/webhooks/stripe`
- Public endpoint.
- Validates Stripe signature and enforces webhook idempotency.

## Critical Safety Rules (Do Not Regress)

### 1) KYC callback user/case mismatch protection
- Mandatory invariant:
  - `kycCase.user.id` MUST equal callback `userExternalId`.
  - If mismatch, return not-found semantics and do not update user/KYC/outbox.
- Enforcement location:
  - `MultiBank-Transaction-Platform/src/main/java/com/boot41/cardplatform/service/onboarding/KycCallbackService.java`
- Required regression tests:
  - `callback_userAndProviderRefBelongToDifferentUsers_throwsNotFound`
  - `callback_approvedAndLinkedUser_activatesUserAndMarksProcessed`

### 2) Card/transaction data safety
- Never store or log PAN/CVV.
- Persist only encrypted/tokenized references + masked metadata.
- Transaction initiation must only use linked card belonging to authenticated user.

### 3) Fraud gate ordering
- Fraud screening decision must execute before Stripe authorization.
- `REVIEW` and `BLOCK` paths must not create Stripe PaymentIntent.

### 4) Stripe webhook safety
- Stripe webhook payload must be verified against `Stripe-Signature`.
- Duplicate webhook event ids with different payload hash must fail with idempotency conflict.

## API/Docs Notes
- Swagger/OpenAPI is enabled.
- Swagger UI: `/swagger-ui.html`
- OpenAPI JSON: `/v3/api-docs`

## Security Configuration (Current)
### Public (`permitAll`)
- `/v1/users/register`
- `/v1/kyc/callback`
- `/v1/webhooks/stripe`
- `/v1/auth/login`
- `/v1/auth/refresh`
- `/v3/api-docs/**`
- `/swagger-ui.html`
- `/swagger-ui/**`
- `/error`

### Protected
- `/v1/user/**` -> `ROLE_USER`
- `/v1/admin/**` -> `ROLE_ADMIN`

## Data Model (Currently Used)
- `cp_users`
- `cp_kyc_cases`
- `cp_user_roles`
- `cp_refresh_tokens`
- `cp_bank_partners`
- `cp_bin_rules`
- `cp_cards`
- `cp_transactions`
- `cp_transaction_attempts`
- `cp_statement_exports`
- `cp_spending_limits`
- `cp_disputes`
- `cp_dispute_evidence`
- `cp_dispute_status_history`
- `cp_reward_rules`
- `cp_reward_ledger`
- `cp_reward_redemptions`
- `cp_idempotency_records`
- `cp_webhook_events`
- `cp_outbox_events`

## Required Env Vars
Run-time defaults are in `application.properties`.
- `DB_USERNAME` (default: `postgres`)
- `DB_PASSWORD` (default: `postgres`)
- `STRIPE_SECRET_KEY` (required for real Stripe calls)
- `STRIPE_WEBHOOK_SECRET` (required for Stripe webhook signature verification)
- `KYC_WEBHOOK_SECRET` (default: `dev_kyc_secret`)
- `APP_DATA_ENCRYPTION_KEY` (has local default, override in non-local envs)
- `JWT_SECRET` (has local default, override in non-local envs)
- `REDIS_HOST` (default: `localhost`)
- `REDIS_PORT` (default: `6379`)

## Local Run / Test Commands
From `MultiBank-Transaction-Platform/`:

```bash
mvn spring-boot:run
```

```bash
mvn test
```

Targeted regressions:

```bash
mvn -Dtest=KycCallbackServiceTest test
```

```bash
mvn -Dtest=TransactionInitiationServiceTest,BankRoutingServiceTest,FraudScreeningServiceTest,TransactionControllerIntegrationTest test
```

```bash
mvn -Dtest=SpendingLimitServiceTest,SpendingLimitEnforcementServiceTest,SpendingLimitControllerIntegrationTest,LedgerQueryServiceTest,StatementExportServiceTest,LedgerControllerIntegrationTest,RewardEarnServiceTest,RewardRuleEvaluationServiceTest,RewardRedemptionServiceTest,RewardsControllerIntegrationTest,DisputeServiceTest,StripeWebhookServiceTest,StripeWebhookControllerIntegrationTest test
```

## Stripe Testing Rule (Important)
For this project, **do not** suggest raw card number API requests like `card[number]=4242...` unless explicitly enabled in the Stripe account.

Preferred test method:
1. Create a **new** PaymentMethod via tokenized card source:
```bash
curl https://api.stripe.com/v1/payment_methods \
  -u "$STRIPE_SECRET_KEY:" \
  -d type=card \
  -d "card[token]=tok_visa"
```

2. Use the returned fresh `pm_...` in `POST /v1/user/cards/link`.

Reason:
- Many Stripe test accounts reject raw card data API access with `invalid_request_error`.
- Predefined IDs (for example `pm_card_visa`) should not be the default recommendation for this project.

## Stripe Webhook Testing Rule (Mandatory)
For this project, manual webhook testing must use **Stripe CLI forwarding** only.

Required approach:
1. Start listener with forwarding:
```bash
stripe listen --forward-to localhost:8080/v1/webhooks/stripe
```
2. Use the CLI-provided signing secret (`whsec_...`) as app `STRIPE_WEBHOOK_SECRET`.
3. Restart the app after changing webhook secret config.
4. Trigger webhook events from Stripe/Stripe CLI instead of manually crafting signed webhook payloads.

Guidance for future manual Swagger test instructions:
- When webhook testing is included, always instruct this Stripe CLI flow first.
- Avoid recommending manual HMAC signing for Stripe webhook requests.
- Manual Swagger steps should focus on application APIs, while Stripe webhooks should be injected via CLI forwarding.

## Postman/Webhook Signature Gotcha
- For KYC callback signature generation, sign the fully resolved JSON body (after variable interpolation), not template text with placeholders.
- Signing unresolved templates causes `401 Invalid webhook signature`.

## Pre-Commit Quality Checklist
1. Run `mvn test`.
2. Verify `KycCallbackServiceTest` still passes (mismatch protection).
3. Verify Flow 3 fraud/routing tests still pass.
4. Verify limits/ledger/rewards/dispute regressions for touched modules.
5. Ensure idempotency behavior remains intact on mutation endpoints.
6. Ensure no sensitive keys/tokens are committed.
7. Avoid committing build artifacts (`target/`) unless explicitly intended.

## Change Management Guidance
- Any onboarding/card/transaction/limits/ledger/rewards/dispute change must include:
  - unit test updates
  - idempotency verification
  - webhook/security checks where applicable
  - outbox side-effect verification
- Preserve explicit invariants and failure-mode tests.
- Avoid silent state transitions.
