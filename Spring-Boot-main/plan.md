# Project Description

## Multi-Bank Credit & Debit Card Transaction Processing Platform
This project is a production-grade financial transaction processing platform built on Spring Boot using a layered monolithic architecture with feature sub-packages. It supports end-to-end card lifecycle operations, transaction authorization, limits enforcement, disputes, rewards, admin program controls, notification orchestration, fraud decisioning, and AI-powered spend intelligence.

## Functional Flows
1. User Registration -> KYC Verification -> Account Activation
Register user with Stripe Customer creation and async third-party KYC verification.

2. Card Linking -> Bank Validation -> Encrypted Card Storage
Create Stripe Payment Method for secure card storage with BIN-based bank partner validation.

3. Transaction Initiation -> Multi-Bank Routing -> Authorization Request
Run fraud screening then create Stripe PaymentIntent for bank routing and authorization.

4. Transaction History -> Filter & Search -> Statement Export
Paginated transaction ledger query with optional Stripe Charge metadata enrichment and async statement export.

5. Spending Limit Configuration -> Threshold Enforcement -> Breach Alert
Enforce per-transaction/daily/monthly spend limits via Redis counters before Stripe PaymentIntent creation.

6. Dispute Raise -> Evidence Submission -> Resolution Tracking
Submit dispute evidence to Stripe Dispute API and track lifecycle via Stripe webhook callbacks.

7. Reward Points Engine -> Earn on Transaction -> Redemption Checkout
Calculate reward points from Stripe webhook events by card tier and MCC with atomic Redis redemption.

8. Admin Panel -> Card Program Management -> Bank Partner Configuration
Manage card program rules with Stripe Product/Price sync and Kafka-driven hot-reload for dependent services.

9. Notification & Alert Engine -> Channel Preference -> Delivery Tracking
Dispatch alerts via user-preferred channels using Kafka events and Stripe webhooks as event sources.

10. Real-Time Fraud Detection State Machine
Spring State Machine pipeline (INITIATED -> FRAUD_SCREENING -> STRIPE_AUTHORIZATION -> CONFIRMED/FLAGGED/BLOCKED) with Drools rules engine evaluating velocity/geo-anomaly/device fingerprint/MCC/amount deviation; 90-sec OTP hold in Redis for flagged transactions; auto card freeze on timeout.

11. AI-Powered Transaction & Spend Intelligence Chatbot
Spring AI + OpenAI GPT-4o with RAG over card program rules and dispute policies; tool calling wired to transaction summary, Stripe Charge metadata, reward lookup, and dispute initiation APIs.

# End-to-End Implementation Plan: Multi-Bank Card Processing Platform (Layered Monolith)

## Summary
Build a **single Spring Boot layered monolith** with **feature sub-packages inside each layer**, **real Stripe integration across all relevant flows**, **mocked async KYC**, **JWT auth + RBAC**, **PostgreSQL + Redis + Kafka**, and strict quality gates.  
This keeps architecture consistent, production-ready, and scalable for all required user/admin flows.

## 1. Architecture Blueprint
1. Style: Layered Monolith with feature sub-packages.
2. Layers: `config`, `security`, `exception`, `controller`, `dto`, `service`, `repository`, `entity`, `event`, `integration`, `idempotency`, `outbox`.
3. Feature sub-packages inside layers: `onboarding`, `card`, `transaction`, `limits`, `ledger`, `dispute`, `rewards`, `admin`, `notification`, `fraud`, `ai`.
4. Data stores:
5. PostgreSQL as system of record.
6. Redis for counters, locks, OTP hold, velocity windows.
7. Kafka for async workflows and decoupled event handling.
8. External systems:
9. Stripe (real integration in all relevant flows).
10. KYC provider mocked async callback.
11. Optional notification providers (email/SMS/push).
12. OpenAI via Spring AI for chatbot tools.

## 2. Target Folder Structure
1. `src/main/java/com/boot41/cardplatform/config`
2. `src/main/java/com/boot41/cardplatform/security`
3. `src/main/java/com/boot41/cardplatform/exception`
4. `src/main/java/com/boot41/cardplatform/controller/onboarding`
5. `src/main/java/com/boot41/cardplatform/controller/card`
6. `src/main/java/com/boot41/cardplatform/controller/transaction`
7. `src/main/java/com/boot41/cardplatform/controller/limits`
8. `src/main/java/com/boot41/cardplatform/controller/ledger`
9. `src/main/java/com/boot41/cardplatform/controller/dispute`
10. `src/main/java/com/boot41/cardplatform/controller/rewards`
11. `src/main/java/com/boot41/cardplatform/controller/admin`
12. `src/main/java/com/boot41/cardplatform/controller/notification`
13. `src/main/java/com/boot41/cardplatform/controller/fraud`
14. `src/main/java/com/boot41/cardplatform/controller/ai`
15. `src/main/java/com/boot41/cardplatform/service/<same feature set>`
16. `src/main/java/com/boot41/cardplatform/repository/<same feature set>`
17. `src/main/java/com/boot41/cardplatform/entity/<same feature set>`
18. `src/main/java/com/boot41/cardplatform/dto/<same feature set>`
19. `src/main/java/com/boot41/cardplatform/event/<same feature set>`
20. `src/main/java/com/boot41/cardplatform/integration/stripe/<same feature set>`
21. `src/main/java/com/boot41/cardplatform/integration/kyc/mock`
22. `src/main/java/com/boot41/cardplatform/idempotency`
23. `src/main/java/com/boot41/cardplatform/outbox`
24. `src/main/resources/db/migration`
25. `src/test/java/com/boot41/cardplatform/unit`
26. `src/test/java/com/boot41/cardplatform/integration`
27. `src/test/java/com/boot41/cardplatform/contract`
28. `src/test/java/com/boot41/cardplatform/e2e`

## 3. Security and Panel Model
1. Auth: JWT access tokens (basic email/password login for now).
2. Roles: `ROLE_USER`, `ROLE_ADMIN`.
3. Panel segmentation:
4. User APIs under `/v1/user/**`.
5. Admin APIs under `/v1/admin/**`.
6. RBAC checks at controller + service boundary.
7. Webhooks exposed separately under `/v1/webhooks/**` with signature verification only.
8. Mandatory controls:
9. Password hashing (BCrypt/Argon2).
10. Correlation ID on every request.
11. PII masking in logs.
12. No PAN/CVV storage.

## 4. Database Schema Plan (Future-Ready)
1. Core tables:
2. `cp_users`
3. `cp_user_roles`
4. `cp_refresh_tokens` (if refresh token flow used)
5. Onboarding:
6. `cp_kyc_cases`
7. Card:
8. `cp_cards` (tokenized Stripe references only)
9. `cp_bank_partners`
10. `cp_bin_rules`
11. Transaction:
12. `cp_transactions`
13. `cp_transaction_attempts`
14. `cp_transaction_metadata`
15. Limits:
16. `cp_spending_limits`
17. Ledger/export:
18. `cp_statement_exports`
19. Dispute:
20. `cp_disputes`
21. `cp_dispute_evidence`
22. Rewards:
23. `cp_reward_rules`
24. `cp_reward_ledger`
25. `cp_reward_redemptions`
26. Admin:
27. `cp_card_programs`
28. `cp_program_bank_config`
29. Notification:
30. `cp_notification_preferences`
31. `cp_notification_deliveries`
32. Fraud:
33. `cp_fraud_cases`
34. `cp_device_fingerprints`
35. Infra:
36. `cp_idempotency_records`
37. `cp_outbox_events`
38. `cp_webhook_events`
39. Index and constraint strategy:
40. Unique on business ids (`email`, `phone`, `stripe_customer_id`, webhook `event_id` by source).
41. Composite indexes for high-volume queries (`user_id+created_at`, `status+created_at`).
42. Enum-backed status fields with explicit transitions.

## 5. Async and Eventing Design
1. Outbox pattern for all domain event publication.
2. Kafka topics:
3. `onboarding.events`
4. `card.events`
5. `transaction.events`
6. `limits.events`
7. `ledger.events`
8. `dispute.events`
9. `rewards.events`
10. `admin.events`
11. `notification.events`
12. `fraud.events`
13. `stripe.webhook.events`
14. Event envelope:
15. `eventId`, `eventType`, `aggregateType`, `aggregateId`, `occurredAt`, `correlationId`, `payloadVersion`, `payload`.
16. Consumer behavior: idempotent processing + DLQ on poison messages.

## 6. Stripe Real Integration Plan by Flow
1. Flow 1 Registration: create Stripe customer in service layer through `integration/stripe/onboarding`.
2. Flow 2 Card Linking: use Stripe PaymentMethod create/attach path and persist tokenized refs.
3. Flow 3 Transaction: create/confirm PaymentIntent after limits + fraud checks.
4. Flow 4 Ledger: enrich from Stripe Charge/PaymentIntent metadata when requested.
5. Flow 5 Limits: no Stripe call until limits pass.
6. Flow 6 Disputes: create/update dispute evidence through Stripe dispute APIs and consume Stripe dispute webhooks.
7. Flow 7 Rewards: compute earn/redemption using internal rules, triggered by Stripe success webhooks and transaction events.
8. Flow 8 Admin: sync Stripe Product/Price with internal card program management.
9. Flow 9 Notifications: consume Stripe webhooks + internal events and dispatch by preference.
10. Flow 10 Fraud: state machine decides allow/flag/block before/around PaymentIntent authorization.
11. Flow 11 AI: read-only Stripe-backed summaries via tool functions with strict authorization.
12. Webhook endpoint: `/v1/webhooks/stripe` using raw-body signature verification and event dedupe.

## 7. KYC Mock Plan
1. Keep KYC async mocked provider in `integration/kyc/mock`.
2. Register flow creates `PENDING` KYC case and triggers async mock callback.
3. Callback updates status to `APPROVED` for current milestone.
4. Keep `REJECTED` and `REVIEW` states in schema/service for future real provider swap.

## 8. Flow-by-Flow Implementation Sequence
1. Phase 1 Foundation:
2. JWT auth, RBAC, global error model, correlation IDs.
3. Flyway baseline migrations.
4. Outbox/idempotency/webhook infra.
5. Stripe client core config and error mapping.
6. Phase 2 Onboarding (Flow 1):
7. Real Stripe customer creation.
8. Mock async KYC callback.
9. Activation transition and events.
10. Phase 3 Card + Limits + Transaction (Flows 2,5,3):
11. Card linking with bank BIN validation.
12. Redis-based spending limit enforcement.
13. Transaction routing + PaymentIntent authorization.
14. Phase 4 Ledger + Disputes + Rewards (Flows 4,6,7):
15. Transaction search/filter/export.
16. Dispute evidence + lifecycle tracking.
17. Reward earn/redemption with Redis lock.
18. Phase 5 Admin + Notification (Flows 8,9):
19. Card program and bank partner config.
20. Stripe Product/Price sync and hot-reload eventing.
21. Multi-channel notification dispatch and tracking.
22. Phase 6 Fraud + AI (Flows 10,11):
23. Spring State Machine + Drools + OTP hold + auto-freeze.
24. Spring AI chatbot with RAG and tool calling.

## 9. Public API Groups
1. `/v1/auth/**` login/refresh/me.
2. `/v1/user/onboarding/**`
3. `/v1/user/cards/**`
4. `/v1/user/transactions/**`
5. `/v1/user/limits/**`
6. `/v1/user/disputes/**`
7. `/v1/user/rewards/**`
8. `/v1/admin/programs/**`
9. `/v1/admin/banks/**`
10. `/v1/admin/reward-rules/**`
11. `/v1/notifications/**`
12. `/v1/webhooks/kyc`
13. `/v1/webhooks/stripe`
14. `/v1/ai/chat`

## 10. Quality Gates (Mandatory)
1. Build fails on test failures and static analysis violations.
2. Unit tests for service/business rules.
3. Integration tests for DB/Redis/Kafka and Stripe adapter stubs.
4. Contract tests for webhook signature and payload compatibility.
5. E2E happy-path tests per flow.
6. Idempotency tests for all mutation endpoints.
7. Migration review required for each schema change.
8. OpenAPI docs updated with every API change.

## 11. Operational Readiness
1. Environments: `local`, `staging`, `prod`.
2. Secrets via env/vault only.
3. Structured logs + metrics + tracing.
4. Alerts for webhook failures, outbox lag, payment failure spikes.
5. Retry with backoff and DLQ strategy for async workers.

## 12. Important Changes/Additions to Interfaces/Types
1. Introduce shared `StripeGateway` core and feature-specific Stripe adapters.
2. Standardize DTO naming by feature and direction (`CreateXRequest`, `XResponse`).
3. Standardize domain status enums for lifecycle transitions.
4. Introduce unified event envelope type for outbox/Kafka.

## 13. Test Scenarios (Critical)
1. Register user with real Stripe customer creation.
2. Async KYC mock callback activates account.
3. Card link stores only tokenized references.
4. Limit breach blocks PaymentIntent creation.
5. Authorized transaction appears in ledger/export.
6. Dispute evidence submission and webhook-driven status update.
7. Reward earn/redemption under concurrency.
8. Admin config updates and downstream refresh.
9. Notification routing by channel preference.
10. Fraud flagged path with OTP timeout card freeze.
11. AI tool-calling only returns authorized user-scoped data.

## 14. Assumptions and Defaults
1. KYC stays mocked async initially.
2. Stripe integration is real from Flow 1 onward.
3. JWT is sufficient auth mechanism for current scope.
4. Single deployable layered monolith remains architecture standard.
5. Feature sub-packages inside layers are mandatory for maintainability.
