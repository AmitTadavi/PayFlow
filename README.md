# PayFlow — Digital Wallet & Simulated Payment System

PayFlow is a backend digital wallet and simulated payment service built with **Java 21**, **Spring Boot 4.2**, **Spring Security (JWT)**, **MySQL**, **Flyway**, **Redis**, **Apache Kafka**, and **OpenAPI/Swagger**. No real money is processed — top-ups are simulated through an internal `WLT-SYSTEM-FUNDING` account so every movement still satisfies double-entry accounting invariants.

## Problem Statement

Naive wallet apps break under retries and concurrent traffic: double-clicking "Pay" charges twice, simultaneous transfers overdraft balances, mutating balance columns destroys audit trails, and synchronous notification calls slow down or break payments. PayFlow demonstrates production-style backend engineering patterns to solve each of those problems cleanly.

## Features

- **Authentication & RBAC:** Registration, login, BCrypt password hashing, stateless HS256 JWT auth, JSON `401`/`403` responses, and `USER` / `ADMIN` role separation (public registration always creates `USER`).
- **Wallets & Double-Entry Ledger:** Every user automatically gets an `INR` wallet (`DECIMAL(19,4)` / `BigDecimal`). Every top-up and transfer writes two immutable (`updatable = false`) `ledger_entries` rows (`DEBIT` and `CREDIT`).
- **Idempotent P2P Transfers:** Requires `Idempotency-Key` header. Stores the key, SHA-256 request payload hash, and serialized response inside the same DB transaction as the transfer — retries return `X-Idempotency-Replayed: true` with no double debit; reusing a key with a different payload returns `409 Conflict`.
- **Concurrency & Deadlock Protection:** Fetches scalar wallet IDs first (avoiding stale Hibernate L1-cache versions), then locks both wallet rows with `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) in ascending ID order.
- **Paginated Transaction History:** Newest-first history showing `INCOMING` / `OUTGOING` direction and counterparty wallet code.
- **Redis Rate Limiting:** Atomic Lua-script fixed-window limiter (`INCR` + `EXPIRE` + `TTL`) scoped per IP on auth endpoints and per authenticated user on top-up/transfer endpoints, returning `429 Too Many Requests` with `X-RateLimit-*` and `Retry-After` headers.
- **Kafka Async Notifications:** Publishes `TransactionCompletedEvent` strictly `AFTER_COMMIT` to topic `payflow.transactions` (keyed by `referenceId`). Consumer persists deduplicated notifications (unique `(user_id, transaction_reference_id, event_type)`).
- **Admin Operations & Reconciliation API:** Role-restricted endpoints to list users/wallets/transactions, freeze/unfreeze user wallets, and verify `SUM(debits) == SUM(credits)` and `SUM(all wallet balances) == 0`.
- **Versioned SQL Migrations & CI:** Flyway migrations (`V1`–`V3`) validated by Hibernate (`ddl-auto: validate`), plus a GitHub Actions workflow running `./mvnw -B test` on Java 21.

## Architecture

```mermaid
flowchart LR
    Client["Client / Swagger UI"] -->|"REST + JWT + Idempotency-Key"| JwtFilter["JwtAuthenticationFilter"]
    JwtFilter --> RateLimit["RateLimitFilter"]
    RateLimit <-->|"Atomic Lua INCR/EXPIRE"| Redis[("Redis 7")]
    RateLimit --> Controllers["Auth / Wallet / Transaction / Notification / Admin Controllers"]
    Controllers --> Services["Service Layer (@Transactional + PESSIMISTIC_WRITE)"]
    Services --> MySQL[("MySQL 8.0 + Flyway")]
    Services -->|"AFTER_COMMIT event"| Publisher["KafkaTransactionEventPublisher"]
    Publisher -->|"payflow.transactions"| Kafka[("Apache Kafka 3.8 KRaft")]
    Kafka --> Consumer["NotificationKafkaConsumer"]
    Consumer -->|"Idempotent insert"| MySQL
```

## Tech Stack

- **Language & Framework:** Java 21, Spring Boot 4.2.1 (modular starters), Spring Security, Spring Data JPA, Spring Validation, Spring Actuator
- **Auth & Docs:** JJWT 0.13.0, SpringDoc OpenAPI / Swagger UI 3.3.1
- **Data & Messaging:** MySQL 8.0, Flyway 12.11, H2 (test profile), Redis 7 (`StringRedisTemplate` + Lua), Apache Kafka 3.8 (KRaft)
- **Testing & CI:** JUnit 5, Mockito, Spring MockMvc, GitHub Actions, Docker Compose

## Quick Start (Docker Compose)

1. Copy `.env.example` to `.env` and fill in your local passwords and a random 32+ character `PAYFLOW_JWT_SECRET` (never commit `.env`).
2. Start MySQL, Redis, and Kafka:
   ```bash
   docker compose up -d
   ```
3. Run the application with the same environment variables loaded:
   ```bash
   ./mvnw spring-boot:run
   ```
   On Windows PowerShell:
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
4. Open Swagger UI at `http://localhost:8080/swagger-ui.html` or check health at `http://localhost:8080/actuator/health`.

## Running Tests (No Docker Needed)

```bash
./mvnw -B test
```

On Windows PowerShell:

```powershell
.\mvnw.cmd -B test
```

The `test` profile runs Flyway migrations against an in-memory H2 database in MySQL mode, with Redis and Kafka auto-configurations disabled (`NoOpRateLimiter` / `NoOpTransactionEventPublisher`). Redis Lua-script logic, the rate-limit servlet filter, and the Kafka producer/consumer JSON pipeline are covered with unit tests.

> **Verification Note:** All 27 unit, integration, and multi-threaded concurrency tests pass on H2 + Mockito (`./mvnw -B test`, verified in GitHub Actions CI). In addition, PayFlow has been verified **end-to-end against live Docker Compose containers** (`mysql:8.0`, `redis:7-alpine`, `apache/kafka:3.8.0`): Flyway `V1`–`V3` migrations, registration/login, simulated top-up, P2P transfer + idempotency replay (`X-Idempotency-Replayed: true`), live Kafka `TRANSFER_RECEIVED` notification delivery, live Redis Lua-script rate limiting (`429 Too Many Requests` + `Retry-After`), and `/api/admin/reconciliation` (`ledgerBalanced: true`, `walletBalancesZero: true`).
>
> *Port tip:* If local port `3306` is already occupied by a native MySQL service, set `MYSQL_HOST_PORT=3307` in `.env` and update `SPRING_DATASOURCE_URL` accordingly.

## API Reference

| Area | Method & Endpoint | Access | Notes |
| :--- | :--- | :--- | :--- |
| **Auth** | `POST /api/auth/register` | Public | Creates `USER` + `0.0000 INR` wallet (IP rate-limited) |
| **Auth** | `POST /api/auth/login` | Public | Returns HS256 JWT (IP rate-limited) |
| **Auth** | `GET /api/auth/me` | Authenticated | Current user profile |
| **Wallets** | `GET /api/wallets/me` | Authenticated | Current wallet code, balance, status |
| **Wallets** | `POST /api/wallets/top-up` | Authenticated | Simulated top-up (user rate-limited) |
| **Transactions** | `POST /api/transactions/transfer` | Authenticated | Requires `Idempotency-Key` header (user rate-limited) |
| **Transactions** | `GET /api/transactions/history` | Authenticated | Paginated (`page`, `size`), newest-first |
| **Notifications** | `GET /api/notifications` | Authenticated | Paginated notifications |
| **Notifications** | `PATCH /api/notifications/{id}/read` | Authenticated | Marks own notification read |
| **Admin** | `GET /api/admin/users` | `ROLE_ADMIN` | Paginated user list |
| **Admin** | `GET /api/admin/wallets` | `ROLE_ADMIN` | Paginated wallet list |
| **Admin** | `PATCH /api/admin/wallets/{code}/freeze` | `ROLE_ADMIN` | Freezes a user wallet |
| **Admin** | `PATCH /api/admin/wallets/{code}/unfreeze` | `ROLE_ADMIN` | Unfreezes a user wallet |
| **Admin** | `GET /api/admin/transactions` | `ROLE_ADMIN` | Paginated global transactions |
| **Admin** | `GET /api/admin/reconciliation` | `ROLE_ADMIN` | Checks `SUM(debits) == SUM(credits)` & `SUM(balances) == 0` |
| **Ops** | `GET /actuator/health`, `GET /v3/api-docs` | Public | Health check & OpenAPI spec |

## Screenshots

Screenshots have not been captured yet. Once running locally, add captures of Swagger UI, a transfer response with `X-Idempotency-Replayed: true`, a `429` rate-limit response, and `/api/admin/reconciliation` under `docs/screenshots/` and link them here.

## Security Notes

- Zero hardcoded secrets, DB passwords, JWT keys, or admin credentials exist in code or Git history.
- Optional admin seeding (`PAYFLOW_SEED_ADMIN_ENABLED`) is `false` by default and reads credentials strictly from environment variables.
