# Presty Backend

Personal lending operations and tracking backend for the Argentine market (`ARS`, `America/Argentina/Buenos_Aires`), built with **Java 21**, **Spring Boot 3.4**, **Spring Modulith**, **PostgreSQL 16**, and **Flyway**.

Presty models a **Hybrid Bridge** lending platform where independent lenders manage private borrowers via direct links or invite codes, optionally opt in to a public discovery directory, originate loans with frozen terms, track immutable double-entry-style ledger balances, process payments with strict waterfall allocation and LIFO reversals, accrue idempotent daily late fees, and evaluate borrowers using a cross-lender deterministic credit score (`0–1000`) plus cached external **BCRA** bureau data.

---

## Core Capabilities

- **Exact Financial Accounting:** All monetary calculations use `BigDecimal` (`NUMERIC(18, 4)` in PostgreSQL) with an append-only `ledger_entries` source of truth. Corrections are recorded strictly as compensating entries (`REVERSAL_*`, `LATE_FEE_WAIVED`).
- **Pure Amortization Engines:** Framework-free `FLAT_SIMPLE` and `FRENCH_AMORTIZATION` schedule calculators supporting `WEEKLY`, `BIWEEKLY`, and `MONTHLY` frequencies with explicit monthly-to-period rate conversion.
- **Hybrid Bridge Onboarding & Privacy:** Global identity with reusable documentary profiles, `ADMIN` lender approval lifecycle, invite codes, opt-in public directory, per-lender KYC verification with anti-spam cooldowns, and strict relationship-scoped access to borrower documents and credit history.
- **Payment Waterfall, Concurrency & LIFO Reversals:** Pessimistic row-level locking (`SELECT ... FOR UPDATE` on `Loan`), mandatory `Idempotency-Key` enforcement on financial writes, deterministic `Late Fee → Interest → Principal` allocation, `422` overpayment protection reporting exact `payoffBalance`, async receipt OCR assistance (`payment_receipt_analyses`), and strict LIFO reversals.
- **Automated Idempotent Delinquency:** Daily scheduled accrual at `00:05 America/Argentina/Buenos_Aires` with `UNIQUE (installment_id, accrual_date)`, isolated per-loan transactions (`REQUIRES_NEW`), and manual lender waivers.
- **Cross-Lender Credit Profile & BCRA Cache:** Pure `CreditScoreCalculator` (`0–1000` with transparent factor breakdown and risk bands) aggregating cross-lender performance without leaking other lenders' identities, paired with TTL-cached `bcra_credit_reports` that degrade gracefully (`UNAVAILABLE` / `NOT_FOUND`).
- **Read-Only Portfolio Analytics & Async Notifications:** Lender-scoped portfolio summaries reconciled against the ledger, upcoming due installments, and `@Async` post-commit WhatsApp/Email dispatch deduplicated via `UNIQUE (deduplication_key)`.

---

## Architecture

Presty is structured as a **Modular Monolith** with strict domain boundaries verified automatically on every build via **Spring Modulith**, **ArchUnit**, and a living **Domain Knowledge Graph** ([`docs/domain-graph/`](docs/domain-graph/README.md)).

```mermaid
flowchart LR
    identity --> shared
    lender --> identity
    lender --> shared
    ledger --> shared
    loan --> identity
    loan --> lender
    loan --> ledger
    loan --> shared
    payment --> identity
    payment --> lender
    payment --> loan
    payment --> ledger
    payment --> shared
    delinquency --> identity
    delinquency --> lender
    delinquency --> loan
    delinquency --> ledger
    delinquency --> shared
    creditprofile --> identity
    creditprofile --> lender
    creditprofile --> loan
    creditprofile --> shared
    portfolio --> identity
    portfolio --> lender
    portfolio --> loan
    portfolio --> ledger
    portfolio --> shared
    notification --> identity
    notification --> shared
```

### Domain Modules (`10/10 Implemented`)

| Module | Package | Responsibility |
| :--- | :--- | :--- |
| **Shared Kernel** | `com.presty.shared` | `MoneyUtils`, `BusinessClock`, `PrestyProperties`, RFC 7807 `GlobalExceptionHandler`, `IdempotencyService`, `FileStoragePort`, OpenAPI config |
| **Identity** | `com.presty.identity` | Stateless HS256 JWT (access/refresh) with live DB status check for instant ban revocation, reusable documentary profile, `ADMIN` global moderation |
| **Lender** | `com.presty.lender` | Lender onboarding & `ADMIN` approval, default rules & allowed frequencies, opt-in Bridge directory, invite codes, per-lender borrower verification/blocks |
| **Ledger** | `com.presty.ledger` | Append-only immutable `ledger_entries` and balance reconciliation (repository access restricted to `com.presty.ledger` by ArchUnit) |
| **Loan** | `com.presty.loan` | Pure amortization engines (`FLAT_SIMPLE`, `FRENCH_AMORTIZATION`), loan simulation, frozen loan requests, approval & disbursement |
| **Payment** | `com.presty.payment` | Pure `PaymentWaterfallEngine`, payment reporting + async OCR analysis, confirmation/rejection, direct recording, strict LIFO reversals |
| **Delinquency** | `com.presty.delinquency` | Scheduled daily late-fee accrual (`00:05` Buenos Aires), manual admin trigger, and lender late-fee waivers |
| **Credit Profile** | `com.presty.creditprofile` | Pure `CreditScoreCalculator` (`0–1000`), relationship-scoped cross-lender history, cached BCRA Central de Deudores lookup |
| **Portfolio** | `com.presty.portfolio` | Strictly read-only lender portfolio summary and upcoming due installment analytics |
| **Notification** | `com.presty.notification` | Event-driven async WhatsApp & Email dispatcher with idempotent `notification_deliveries` and outage isolation |

### Enforced Engineering Invariants

1. **Exact Money & Calendar Dates:** `BigDecimal` / `NUMERIC(18, 4)` for money and rates; `LocalDate` / `DATE` in `America/Argentina/Buenos_Aires` for due/accrual dates; `Instant` / `TIMESTAMPTZ` (UTC) for audit timestamps.
2. **Pure Financial Engines:** Classes under `..domain.engine..` (`loan`, `payment`, `creditprofile`) must have zero `org.springframework..`, `jakarta.persistence..`, or `org.hibernate..` imports (verified by [`ModulithArchitectureTest`](src/test/java/com/presty/architecture/ModulithArchitectureTest.java)).
3. **Immutable Append-Only Ledger:** Never `UPDATE` or `DELETE` rows in `ledger_entries`; only `com.presty.ledger` may access `LedgerEntryRepository`.
4. **Concurrency & Idempotency:** Financial mutations acquire `SELECT ... FOR UPDATE` on the target `Loan` and enforce `Idempotency-Key`.
5. **Immutable Migrations:** Applied Flyway migrations are never edited; schema evolution always uses new versioned migrations (`V<N>__*.sql`).

---

## Database Schema

Managed via Flyway with Hibernate `ddl-auto: validate` across **15 normalized PostgreSQL 16 tables**:

- [`V1__init_schema.sql`](src/main/resources/db/migration/V1__init_schema.sql): `users`, `lenders`, `lender_settings`, `lender_allowed_frequencies`, `lender_borrowers`, `loan_products`, `loans`, `installments`, `payments`, `ledger_entries`, `late_fee_accruals`, `idempotency_keys`.
- [`V2__bridge_model_and_integrations.sql`](src/main/resources/db/migration/V2__bridge_model_and_integrations.sql): Hybrid Bridge columns/constraints + `bcra_credit_reports`, `payment_receipt_analyses`, `notification_deliveries`.

---

## REST API Overview (46 Endpoints)

Interactive API documentation is exposed via Swagger UI at `/swagger-ui.html` and OpenAPI JSON at `/v3/api-docs`. All protected endpoints require `Authorization: Bearer <token>`, and financial write mutations require an `Idempotency-Key` header.

| Domain | Base Paths | Highlights |
| :--- | :--- | :--- |
| **Identity** (8) | `/api/v1/auth/*`, `/api/v1/profile/identity`, `/api/v1/admin/users/*` | Register, login, refresh, documentary profile CRUD, admin suspend/ban/unban |
| **Lender** (16) | `/api/v1/lenders/*`, `/api/v1/lender/*`, `/api/v1/admin/lenders/*` | Lender application & admin approval, public Bridge directory, join-by-code, verification requests, settings, borrower KYC & local blocks |
| **Loan** (10) | `/api/v1/loans/*` | Simulation, borrower requests, direct origination, approve/reject/cancel, installments & immutable ledger view |
| **Payment** (6) | `/api/v1/loans/{id}/payments/*`, `/api/v1/payments/*` | Borrower report + OCR analysis, direct payment, confirm/reject, strict LIFO reversal |
| **Delinquency** (2) | `/api/v1/loans/{id}/installments/{instId}/waive-late-fee`, `/api/v1/admin/delinquency/run` | Manual late-fee waiver and idempotent daily accrual trigger |
| **Credit Profile** (2) | `/api/v1/credit-profiles/me`, `/api/v1/credit-profiles/{userId}` | Cross-lender score breakdown (`0–1000`) and cached BCRA report |
| **Portfolio** (2) | `/api/v1/portfolio/summary`, `/api/v1/portfolio/upcoming-due` | Ledger-reconciled lender summary and upcoming/overdue installments (`days` in `0..90`) |

---

## Tech Stack

- **Runtime & Framework:** Java 21, Spring Boot `3.4.5`, Maven Wrapper (`./mvnw`)
- **Modularity & Architecture:** Spring Modulith `1.3.5`, ArchUnit
- **Persistence:** PostgreSQL `16`, Spring Data JPA (Hibernate 6 `validate`), Flyway
- **Security & API Docs:** Spring Security (stateless HS256 JWT via JJWT), SpringDoc OpenAPI `2.8` (Swagger UI), RFC 7807 `ProblemDetail`
- **Testing:** JUnit 5, AssertJ, Mockito, Testcontainers (PostgreSQL `16-alpine`), MockMvc

---

## Local Development

### Prerequisites
- **Java 21** (JDK 21)
- **Docker** (for local PostgreSQL and Testcontainers integration tests)

### 1. Start PostgreSQL 16
```bash
docker compose up -d
```

### 2. Run the Full Verification Suite
Runs unit tests, Spring Modulith boundary verification, ArchUnit checks, `DomainGraphIntegrityTest`, and Testcontainers PostgreSQL 16 integration tests (**54 tests total**):
```bash
./mvnw verify
```

### 3. Run the Application Locally
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

With the `local` profile active:
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **Health Check:** `http://localhost:8080/actuator/health`
- **Bootstrap Admin (dev only):** `admin@presty.local` / `Admin1234!`

---

## Configuration & Environment Variables

| Variable | Default | Description |
| :--- | :--- | :--- |
| `POSTGRES_HOST` / `POSTGRES_PORT` / `POSTGRES_DB` | `localhost` / `5432` / `presty` | PostgreSQL connection target |
| `POSTGRES_USER` / `POSTGRES_PASSWORD` | `presty` / `presty_local_dev` | PostgreSQL credentials |
| `PRESTY_JWT_SECRET` | _(required outside `local`/`test`)_ | HS256 signing secret (minimum 32 bytes) |
| `PRESTY_CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:3000` | Comma-separated allowed CORS origins for web frontends (`presty-web`) |
| `PRESTY_BOOTSTRAP_ADMIN_EMAIL` / `PRESTY_BOOTSTRAP_ADMIN_PASSWORD` | _(optional; set in `local`)_ | Seeds the initial `ADMIN` account on startup if absent |
| `PRESTY_BCRA_ENABLED` / `PRESTY_BCRA_CACHE_TTL_HOURS` | `false` / `24` | Enables external BCRA bureau lookups and configures cache TTL |
| `PRESTY_OCR_ENABLED` | `false` | Enables async AI receipt OCR extraction |
| `PRESTY_WHATSAPP_ENABLED` / `PRESTY_EMAIL_ENABLED` | `false` / `false` | Enables outbound WhatsApp / Email notification channels |

---

## Testing & CI

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs `./mvnw -B verify` on every push and pull request against `main`, enforcing:

- **Unit Tests (41):** Pure amortization strategies (`FLAT_SIMPLE`, `FRENCH_AMORTIZATION`), `PaymentWaterfallEngine`, `CreditScoreCalculator`, `NotificationDispatcherService`, `MoneyUtils`, `BusinessClock`, `JwtTokenProvider`, RFC 7807 `GlobalExceptionHandler`.
- **Architecture & Domain Graph Guards:** `ModulithArchitectureTest` (module boundaries, pure `..domain.engine..`, ledger encapsulation) and `DomainGraphIntegrityTest` (frontmatter validity, edges, and compiled `code_refs`).
- **Integration Tests (13, Testcontainers PostgreSQL 16):** Flyway migrations (`V1` + `V2`), `IdempotencyService`, identity & instant ban revocation, Bridge lender onboarding & KYC, loan origination & ledger reconciliation, payment waterfall/concurrency/LIFO reversals & delinquency accrual, cross-lender credit profile privacy & BCRA cache, lender-scoped portfolio analytics, and async idempotent notifications.

---

## Further Documentation

- [`AGENTS.md`](AGENTS.md) — Engineering protocol, module map, and mandatory invariants.
- [`docs/domain-graph/README.md`](docs/domain-graph/README.md) — Living architectural domain graph (Obsidian/Foam compatible, verified in CI).
