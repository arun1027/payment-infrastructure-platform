# Payments Ledger Platform

A full-stack payments ledger: a Spring Boot API that moves money between accounts with double-entry bookkeeping, idempotent writes and concurrency-safe balances, plus a React dashboard.

- **Live demo:** [LIVE_URL](https://claude.ai/chat/LIVE_URL) *(free hosting: the first request after idle takes about a minute to wake)*
- **Demo login:** register any email with an 8+ character password.

## What it demonstrates

- **Double-entry ledger.** Every money movement writes a debit and a credit of equal amount. All balances always sum to zero, and a reconciliation check proves it.
- **Idempotent writes.** Retrying a request with the same `Idempotency-Key` returns the original result instead of moving money twice.
- **Concurrency safety.** Rows are locked in a consistent order, so simultaneous transfers cannot overdraw an account or deadlock.
- **Money as integers.** Amounts are stored as `long` cents. There is no floating point anywhere, including the frontend.
- **Per-user isolation.** JWT auth, ownership checks on every account query, and an `ADMIN` role for privileged endpoints.

## Architecture

```mermaid
flowchart TD
  C["Client: React UI"] -->|POST + Idempotency-Key| API["API layer: controllers, validation, error mapping"]
  API --> TX
  subgraph TX ["One database transaction"]
    IDEM["IdempotencyService: claim key, replay or reject"]
    LEDGER["LedgerService: lock rows by ID, post debit and credit"]
    IDEM --> LEDGER
  end
  TX --> DB[("PostgreSQL: accounts, transactions, ledger_entries, idempotency_keys, users")]
```

A transfer, step by step:

1. The client sends `POST /v1/transfers` with an `Idempotency-Key` header.
2. The API validates the body and hashes `method + path + canonical JSON body`.
3. `IdempotencyService` tries to insert the key:
   - **New key:** run the transfer.
   - **Same key and same body:** return the stored response with `Idempotent-Replayed: true`.
   - **Same key and a different body:** return `422 IDEMPOTENCY_KEY_REUSED`.
4. `LedgerService` locks both accounts with `SELECT ... ORDER BY id FOR UPDATE`, checks currency and funds, writes one `transactions` row and two `ledger_entries`, and updates both balances.
5. Steps 3 and 4 commit together. Any failure rolls back everything, including the idempotency key, so a retry is always safe.

## Tech stack

| Layer | Technology |
| --- | --- |
| Backend | Java 21, Spring Boot 4, Spring Security (JWT), JDBC |
| Database | PostgreSQL 16, Flyway migrations |
| Frontend | React, TypeScript, Vite, TanStack Query |
| Testing | JUnit 5, Testcontainers, Vitest, Playwright |
| Delivery | Docker, `docker compose`, GitHub Actions, Render |

## Quickstart

### Run everything with Docker

Requires Docker. From the repository root:

```bash
cp .env.example .env
# edit .env: set DB_PASSWORD and a JWT_SECRET of at least 32 random bytes
docker compose up --build
```

Open `http://localhost:3000`. The database and API are reachable only through the frontend's nginx proxy.

### Run for development

```bash
# 1. Database
cd payment-service
docker compose up -d

# 2. Backend (http://localhost:8080)
./mvnw spring-boot:run
# Windows: .\mvnw spring-boot:run

# 3. Frontend (http://localhost:5173), in a second terminal
cd frontend
npm install
npm run dev
```

## API

All money-moving endpoints require an `Idempotency-Key` header. Everything except `/v1/auth/*` requires `Authorization: Bearer <token>`.

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/v1/auth/register` | Create a user |
| `POST` | `/v1/auth/login` | Get a 15-minute access token |
| `POST` | `/v1/accounts` | Create an account |
| `GET` | `/v1/accounts` | List your accounts |
| `GET` | `/v1/accounts/{id}` | One account and its balance |
| `POST` | `/v1/accounts/{id}/deposits` | Deposit |
| `POST` | `/v1/accounts/{id}/withdrawals` | Withdraw |
| `POST` | `/v1/transfers` | Transfer between accounts |
| `GET` | `/v1/accounts/{id}/entries?limit=20&cursor=...` | Paginated history (keyset) |
| `POST` | `/v1/transactions/{id}/reversals` | Reverse a transaction (admin) |
| `GET` | `/v1/admin/reconciliation` | Verify ledger invariants (admin) |

### Example: an idempotent retry

```bash
KEY=$(uuidgen)
BODY='{"fromAccountId":"<A>","toAccountId":"<B>","amount":2500}'

curl -s -X POST http://localhost:8080/v1/transfers \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -H "Idempotency-Key: $KEY" -d "$BODY"
# {"transactionId":"ccb84dcb-..."}

# Same request again: same transaction ID, money moves only once
curl -si -X POST http://localhost:8080/v1/transfers \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -H "Idempotency-Key: $KEY" -d "$BODY" | grep -i -E "idempotent-replayed|transactionId"
```

### Errors

Every error uses one shape: `{"error": {"code": "...", "message": "..."}}`.

| Code | HTTP | When |
| --- | --- | --- |
| `VALIDATION_ERROR` | 400 | Bad amount, missing header, same source and destination |
| `INVALID_CREDENTIALS` | 401 | Wrong email or password |
| `ACCOUNT_NOT_FOUND` | 404 | Unknown account, or one you do not own |
| `REQUEST_IN_PROGRESS` | 409 | Same key still being processed |
| `EMAIL_TAKEN` | 409 | Email already registered |
| `INSUFFICIENT_FUNDS` | 422 | Balance too low |
| `CURRENCY_MISMATCH` | 422 | Accounts use different currencies |
| `IDEMPOTENCY_KEY_REUSED` | 422 | Same key, different request body |
| `RATE_LIMITED` | 429 | Too many login attempts |

## Design decisions

- **Integer cents, never floats.** Balances and amounts are `long` minor units in Java, `BIGINT` in Postgres, and parsed with integer math in the frontend. Rounding errors cannot occur.
- **Double-entry with append-only entries.** Each transaction has a debit and a credit of equal amount, so `sum(all balances) = 0`. Entries are never updated or deleted. Corrections are new reversal transactions linked by `reverses_id`, and a unique index prevents reversing the same transaction twice.
- **The idempotency key commits in the same database transaction as the money movement.** A crash can never leave "money moved but key not recorded" or the reverse. If the transaction rolls back, the key disappears and the client can retry with the same key. Concurrent duplicates block on the key's primary key until the first request commits, then replay its response.
- **Locks are taken in ID order.** Transfers A to B and B to A running at the same time both lock the lower ID first, so they cannot deadlock.
- **Pessimistic locking plus database constraints.** `SELECT ... FOR UPDATE` serializes access to an account's balance. A `CHECK (balance >= 0)` constraint on customer accounts is the backstop: even a service-layer bug cannot overdraw.
- **Keyset pagination.** History uses `WHERE id < :cursor ORDER BY id DESC LIMIT n` instead of `OFFSET`. It stays fast on large tables and does not skip or repeat rows when new entries arrive between pages.
- **Ownership returns 404, not 403.** A user probing for someone else's account ID learns nothing about whether it exists.
- **The frontend generates one idempotency key per intended action.** The key is reused on retry and rotated only after success or when the user edits the form. Double-clicks and network retries cannot move money twice.

## Testing

| Suite | What it proves |
| --- | --- |
| Ledger tests (Testcontainers + Postgres) | Transfers, insufficient funds leaving balances unchanged, unknown account, currency mismatch |
| Idempotency tests | Replay returns the same result; 50 parallel requests with one key move money exactly once |
| Concurrency tests | 10,000 random transfers conserve the total and never go negative; opposing transfers do not deadlock; 50 threads withdrawing from an account holding 100 yields exactly 10 successes |
| Reconciliation tests | A healthy ledger passes; a deliberately corrupted balance is detected |
| Pagination, reversal and ownership tests | Cursor paging over 120 entries; reversal restores balances and cannot repeat; one user cannot read or move another user's money |
| Vitest | Money parsing and formatting without floating-point drift |
| Playwright | Double-clicking Send on a slowed request moves money exactly once |

```bash
cd payment-service && ./mvnw test   # backend
cd frontend && npm test             # unit tests
cd frontend && npm run test:e2e     # end to end (needs the backend running)
```

The reconciliation endpoint checks three invariants: each account's balance equals the sum of its entries, each transaction's debits equal its credits, and all balances sum to zero. It also runs on a schedule and logs an error if any check fails.

## Production readiness

- **Secrets come from environment variables.** The `prod` profile has no defaults, so the app refuses to start if one is missing, or if the JWT secret is under 32 bytes.
- **Graceful shutdown, Hikari timeouts, and Postgres `lock_timeout` and `statement_timeout`** so a stuck lock fails fast.
- **Structured JSON logs in production**, with an `X-Request-Id` on every request and response.
- **Login rate limiting, amount caps, request validation, and standard security headers.**
- **Containers run as a non-root user.** CI runs backend, frontend and end-to-end tests on every push.

## Limitations

- **Demo deposits.** Any user can deposit into their own account. A real system would credit accounts only from verified payment-provider webhooks.
- **Single currency.** The external counterparty account is USD only. Multi-currency would need per-currency external accounts and exchange rates.
- **In-memory rate limiter.** It works for one instance. Several instances would need Redis or a gateway.
- **No refresh tokens.** Access tokens last 15 minutes, then the user logs in again.
- **Free hosting.** The service sleeps after 15 minutes idle, and the free database expires after 30 days.

## What I would do at scale

An outbox table and event stream for downstream consumers, sharding or partitioning by account, asynchronous reconciliation, refresh-token rotation, and a managed secrets store.

## Project structure

- `payment-service/` — Spring Boot API, Flyway migrations, tests
- `frontend/` — React + TypeScript app, Vitest and Playwright tests
- `docker-compose.yml` — Full stack: database, backend, frontend
- `.github/workflows/` — CI pipeline
