# Functional Flow 4 Spec (Layered Monolith): Transaction History -> Filter & Search -> Statement Export

## 1. Goal
Implement Flow 4 in layered monolithic style:
- provide paginated transaction history (ledger) for authenticated users
- support filter and search over transaction data
- optionally enrich response with Stripe Charge/PaymentIntent metadata
- support asynchronous statement export and status/result retrieval

## 2. Architecture Context (Layered Monolith)
### Layers used for this flow
- `controller/ledger`: ledger history and statement export endpoints
- `service/ledger`: query orchestration, filter/search handling, enrichment, export workflow
- `repository/ledger`: transaction query specifications and export job persistence
- `entity/ledger`: statement export entity and enums
- `dto/ledger`: request/response contracts for history/search/export
- `integration/stripe/ledger`: optional metadata enrichment adapter
- shared: `security`, `exception`, `outbox`, `idempotency` (for export request dedupe if enabled)

### Layer rules
- Controller calls service only.
- Ledger service coordinates repositories + optional Stripe adapter + outbox.
- Repository handles persistence/query only.

## 3. In Scope
- Authenticated user paginated transaction ledger query
- Multi-criteria filtering (date range, status, amount range, card reference, merchant hints)
- Text search on safe indexed fields (for example merchant name/reference)
- Optional Stripe enrichment toggle in history endpoint
- Async statement export request creation and background processing model
- Export status endpoint and downloadable artifact reference when completed

## 4. Out of Scope
- Dispute creation from ledger entries
- Reward points accrual/redemption behavior
- Admin analytics/reporting dashboards
- Real-time push notifications for export completion (can be event-ready only)

## 5. Functional Requirements
1. Expose transaction history endpoint under authenticated user APIs (`/v1/user/**`).
2. Return only transactions owned by authenticated user.
3. Support page-based pagination (stable ordering by `createdAt desc, id desc`).
4. Support optional filters:
- `fromDate`, `toDate`
- `status`
- `minAmount`, `maxAmount`
- `cardId` (must belong to same user)
- `currency`
5. Support search query over allowed fields (for example merchant name/reference); do not expose sensitive values.
6. Support optional enrichment flag `includeStripeMetadata`.
7. When enrichment is enabled, fetch selected Charge/PaymentIntent metadata via Stripe adapter with bounded timeout/fallback.
8. Enrichment must be non-authoritative and safety-checked:
- allowlist metadata keys only
- never expose identity keys like `user_id`/`customer_id`
- drop metadata when `metadata.transaction_id` mismatches local transaction id
9. If Stripe enrichment fails or metadata is dropped due to integrity checks, keep base ledger response successful and include partial enrichment indicator.
10. Expose statement export creation endpoint (async job) with export criteria snapshot.
11. Export job must track lifecycle (`QUEUED`, `PROCESSING`, `COMPLETED`, `FAILED`, `EXPIRED`).
12. Expose export status endpoint and short-lived API download token/path on completion.
13. Write outbox events for export requested/completed/failed.
14. Enforce response and file content scoping to authenticated user only with fail-fast ownership checks.

## 6. Non-Functional Requirements
- Security: JWT + `ROLE_USER`; strict ownership checks
- Privacy: no PAN/CVV or secret tokens in response/log/export
- Performance: paginated DB queries with proper indexes (`user_id + created_at`)
- Reliability: export retries with backoff and terminal failure reason
- Observability: correlation ID, query latency, export job metrics

## 7. Proposed API Contract

## 7.1 Transaction History Query
`GET /v1/user/transactions/history`

Query params (optional unless noted):
- `page` (default `0`)
- `size` (default `20`, max `100`)
- `fromDate`, `toDate` (ISO-8601)
- `status` (enum)
- `minAmount`, `maxAmount`
- `currency`
- `cardId`
- `q` (search text)
- `includeStripeMetadata` (default `false`)

Success (`200 OK`):
```json
{
  "content": [
    {
      "transactionId": "uuid",
      "createdAt": "2026-03-04T06:25:45Z",
      "amount": 125.50,
      "currency": "USD",
      "status": "AUTHORIZED",
      "merchantName": "Acme Store",
      "cardMasked": "**** **** **** 4242",
      "stripe": {
        "paymentIntentId": "pi_xxx",
        "chargeId": "ch_xxx",
        "metadata": {
          "route": "BANK_US_EAST_01"
        }
      }
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 431,
  "totalPages": 22,
  "hasNext": true,
  "enrichment": {
    "requested": true,
    "partialFailure": false
  }
}
```

Error codes:
- `400` invalid filter/date/amount range
- `401` unauthorized
- `403` user-card ownership violation for `cardId`

## 7.2 Statement Export Request (Async)
`POST /v1/user/transactions/statements/exports`

Headers:
- `Authorization: Bearer <jwt>`
- `Idempotency-Key` (required for dedupe)

Request body:
```json
{
  "format": "CSV",
  "filters": {
    "fromDate": "2026-02-01T00:00:00Z",
    "toDate": "2026-02-29T23:59:59Z",
    "status": ["AUTHORIZED", "AUTH_FAILED"],
    "currency": "USD"
  },
  "includeStripeMetadata": false
}
```

Accepted (`202 Accepted`):
```json
{
  "exportId": "uuid",
  "status": "QUEUED",
  "requestedAt": "2026-03-04T06:30:12Z"
}
```

## 7.3 Statement Export Status
`GET /v1/user/transactions/statements/exports/{exportId}`

Success (`200 OK`):
```json
{
  "exportId": "uuid",
  "status": "COMPLETED",
  "format": "CSV",
  "fileName": "statement_2026-02.csv",
  "downloadPath": "/v1/user/transactions/statements/exports/{exportId}/download",
  "downloadToken": "short_lived_token",
  "expiresAt": "2026-03-05T06:35:00Z"
}
```

## 8. Processing Flow (Layered)
1. Controller validates JWT/query params and delegates to ledger service.
2. Service builds validated query criteria scoped to authenticated user.
3. Repository executes paginated query with indexed predicates.
4. If enrichment requested, service calls Stripe ledger adapter for mapped transaction references.
5. Service merges enrichment non-blockingly (graceful partial-failure model).
6. Controller returns paginated response payload.
7. For export request, service snapshots filters, creates export job row (`QUEUED`), and emits `ledger.statement.export.requested.v1`.
8. Async worker picks queued job, streams result into statement file storage, updates status to `COMPLETED`/`FAILED`, emits terminal event.
9. History/export paths include defense-in-depth ownership checks; if any row belongs to a different user, request/export fails to prevent leakage.

## 9. Persistence (Flow 4)
Primary tables:
- `cp_transactions` (source ledger records)
- `cp_cards` (masked metadata for display joins)
- `cp_statement_exports` (new export job tracking)
- `cp_outbox_events`
- optional: `cp_idempotency_records` for export request dedupe

Suggested `cp_statement_exports` fields:
- `id`, `user_id`, `format`, `filters_json`, `include_stripe_metadata`
- `status`, `failure_reason`, `file_uri`, `file_checksum`, `expires_at`
- `requested_at`, `started_at`, `completed_at`, `created_at`, `updated_at`

## 10. Events (Flow 4)
- `ledger.statement.export.requested.v1`
- `ledger.statement.export.completed.v1`
- `ledger.statement.export.failed.v1`

## 11. Security & Compliance Constraints
1. Ledger and export data must be strictly user-scoped.
2. Never expose/store PAN/CVV in API responses, exports, logs, or events.
3. Enrichment metadata must be allowlisted to safe fields only.
4. Identity-like enrichment keys (`user_id`, `customer_id`) must never be returned in API/export.
5. Download tokens must be short-lived and user-bound.

## 12. Acceptance Criteria
1. User can fetch paginated transaction history with filters/search.
2. History endpoint returns only authenticated user's transactions.
3. Optional Stripe enrichment works and degrades gracefully on Stripe errors/integrity drops.
4. User can request statement export and receive `QUEUED` async response.
5. Export status progresses correctly to `COMPLETED`/`FAILED`.
6. Completed export is retrievable only by owning user until expiry.
7. Outbox events are persisted for export lifecycle transitions.

## 13. Test Scenarios
- History query happy path with pagination
- Filter combinations (date/status/amount/card/currency)
- Search behavior and sorting stability across pages
- Ownership enforcement (cannot query another user's card scope)
- Ownership enforcement (cross-user row detection fails fast in history/export)
- Enrichment on/off behavior and fallback on Stripe adapter timeout/error
- Enrichment metadata redaction (`user_id`/`customer_id`) and transaction_id integrity mismatch handling
- Export request idempotency behavior
- Export lifecycle worker transitions + failure retry path
- Download authorization and expiry handling
