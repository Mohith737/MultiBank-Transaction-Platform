# Layered Monolithic Architecture (Updated)

## Summary
The platform architecture is standardized as a **Layered Monolithic Architecture** (single Spring Boot deployable) to reduce structural complexity while keeping production-grade reliability and clear separation of concerns.

This architecture supports all functional flows:
1. User Registration -> KYC -> Account Activation
2. Card Linking -> Bank Validation -> Encrypted Card Storage
3. Transaction Initiation -> Multi-Bank Routing -> Authorization
4. Transaction History -> Filter/Search -> Statement Export
5. Spending Limits -> Threshold Enforcement -> Breach Alert
6. Dispute Raise -> Evidence -> Resolution Tracking
7. Reward Points -> Earn -> Redemption
8. Admin Panel -> Card Program -> Bank Partner Config
9. Notification & Alert Engine
10. Real-Time Fraud Detection State Machine
11. AI-Powered Transaction & Spend Intelligence Chatbot

---

## 1. Core Architecture Style
- **Single deployable Spring Boot service**
- **Layered structure** instead of per-feature module nesting
- **Strong service-layer orchestration** for business workflows
- **Asynchronous processing via events** where required

### Layers
- `controller`: HTTP endpoints, request validation, response mapping
- `service`: business logic, orchestration, transactional boundaries
- `repository`: persistence access via Spring Data JPA
- `entity`: JPA entities and enums
- `dto`: API request/response contracts
- `integration`: Stripe/KYC/Bank/Notification/OpenAI adapters
- `config`: security, async, redis, kafka, openapi, app config
- `security`: auth/webhook signature utilities
- `exception`: centralized error model and handlers
- `idempotency`: idempotency records and replay/conflict handling
- `outbox`: reliable event persistence for async workflows
- `event`: event envelopes and typed event payloads

---

## 2. Runtime Components
- **PostgreSQL**: source of truth (users, cards, transactions, disputes, rewards, outbox, webhook logs)
- **Redis**: limits counters, OTP hold state, velocity keys, atomic locks
- **Kafka**: async event distribution and decoupled processing
- **Stripe**: customer/payment method/payment intent/dispute/product-price/webhooks
- **KYC provider**: async verification callbacks (mocked in Flow 1 milestone)
- **OpenAI + Spring AI**: chatbot tool-calling and RAG (future flow)

---

## 3. Reliability and Production Standards
- Idempotency on mutation APIs (`Idempotency-Key`)
- Outbox pattern for DB-to-event reliability
- Webhook signature verification + replay protection (`X-Event-Id`)
- Retry policies (bounded exponential backoff) for transient integration failures
- Structured logs with correlation IDs
- Flyway migrations + `ddl-auto=validate`

---

## 4. Layered Package Structure (Target)

```text
MultiBank-Transaction-Platform/
├── src/main/java/com/boot41/cardplatform/
│   ├── CardPlatformApplication.java
│   ├── controller/
│   ├── service/
│   ├── repository/
│   ├── entity/
│   ├── dto/
│   ├── integration/
│   │   ├── stripe/
│   │   ├── kyc/
│   │   ├── bank/
│   │   ├── notification/
│   │   └── ai/
│   ├── config/
│   ├── security/
│   ├── exception/
│   ├── idempotency/
│   ├── outbox/
│   └── event/
├── src/main/resources/
│   ├── application.properties
│   └── db/migration/
└── src/test/java/com/boot41/cardplatform/
    ├── unit/
    ├── integration/
    ├── contract/
    └── e2e/
```

---

## 5. Current and Future Flow Mapping in Layered Monolith
- Flow-specific logic is grouped by naming inside service/controller/repository (not module folders).
- Example naming:
  - `UserRegistrationController`, `UserRegistrationService`
  - `CardLinkingService`, `TransactionAuthorizationService`
  - `DisputeService`, `RewardsService`, `FraudStateMachineService`
- Shared cross-flow concerns remain centralized (`idempotency`, `outbox`, `security`, `integration`).

---

## 6. Design Principles (Locked)
- No business logic in controllers.
- Controllers do not access repositories directly.
- Integrations are invoked from service layer only.
- Keep APIs versioned under `/v1`.
- Maintain backward-compatible contracts where possible.
- Keep data model stable and explicit with migration scripts.

---

## 7. Why Layered Monolith for This Project
- Lower complexity than feature-module nesting for current team stage.
- Faster onboarding and easier navigation.
- Production-ready patterns still preserved (idempotency, outbox, webhooks, auditability).
- Future flows can be added without architecture rewrite.
