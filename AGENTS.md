# AGENTS.md — Presty Backend Engineering Protocol

This repository contains the **Presty** backend (`Java 21`, `Spring Boot 3`, `Maven`, `Spring Modulith`, `PostgreSQL`, `Flyway`).

## Architectural Model

Presty is structured as a **modular monolith** with strict domain boundaries verified by Spring Modulith and ArchUnit:

- `com.presty.shared` — Shared Kernel (`OPEN` module): money utilities, business clock, idempotency, error handling (RFC 7807), storage ports, typed properties.
- `com.presty.identity` — Authentication (JWT), unique global user lifecycle, reusable documentary profile, and `ADMIN` global suspensions/bans.
- `com.presty.lender` — Lender onboarding & `ADMIN` approval, default lending rules (`lender_settings`, `lender_allowed_frequencies`), opt-in Bridge directory, invite codes, and per-lender borrower verification/blocks (`lender_borrowers`).
- `com.presty.loan` — Simulation, pure amortization engines (`FLAT_SIMPLE`, `FRENCH_AMORTIZATION`), frozen loan requests, approval/disbursement.
- `com.presty.ledger` — Append-only immutable financial ledger (`ledger_entries`) and reconciliation.
- `com.presty.payment` — Payment reporting, async AI receipt OCR assistance (`payment_receipt_analyses`), confirmation/rejection, pure `PaymentWaterfallEngine`, LIFO reversals.
- `com.presty.delinquency` — Scheduled daily late-fee accrual (`00:05 America/Argentina/Buenos_Aires`) and manual waivers.
- `com.presty.creditprofile` — Relationship-scoped cross-lender credit profile, deterministic score (`0–1000`), and cached BCRA external bureau reports (`bcra_credit_reports`).
- `com.presty.portfolio` — Lender portfolio summary and upcoming due installments.
- `com.presty.notification` — Event-driven asynchronous WhatsApp & Email dispatcher with idempotent `notification_deliveries`.

## Mandatory Engineering Invariants

1. **Exact Monetary Arithmetic:** Always use `BigDecimal` in Java and `NUMERIC(18, 4)` in PostgreSQL. Never use `float` or `double` for money or rates.
2. **Calendar Dates vs. Audit Timestamps:** Due dates and accrual dates must use `LocalDate` / `DATE` in `America/Argentina/Buenos_Aires`. Audit timestamps use `Instant` / `TIMESTAMPTZ` (UTC).
3. **Immutable Ledger:** Never `UPDATE` or `DELETE` rows in `ledger_entries`. Corrections must be recorded as compensating entries (`REVERSAL_*`, `LATE_FEE_WAIVED`). Only `com.presty.ledger` may access `LedgerEntryRepository`.
4. **Concurrency & Idempotency:** Financial mutations on a loan (payment confirmation, LIFO reversal, late-fee accrual, waiver) must acquire a pessimistic lock (`SELECT ... FOR UPDATE`) on the target `Loan`. Write endpoints must enforce `Idempotency-Key`.
5. **Pure Financial Engines:** Classes under `..domain.engine..` must remain framework-free (no `org.springframework..` or `jakarta.persistence..` imports).
6. **Immutable Migrations:** Never modify an already-applied Flyway migration; always create a new versioned migration (`V<N>__description.sql`).

## Domain Graph Workflow (`docs/domain-graph/`)

`docs/domain-graph/` is the living architectural graph of the system (compatible with Obsidian/Foam and verified automatically in CI).

1. **Before modifying a domain:** Read `docs/domain-graph/<domain>.md` and every linked node in `connects_to` to verify invariants and cross-domain contracts.
2. **When adding endpoints, services, fixes, or improvements:** Update the corresponding domain node (`endpoints`, `invariants`, `code_refs`, `fixes`, `improvements`, `connects_to`).
3. **Keep it strictly technical:** `docs/domain-graph/` records system architecture, contracts, and technical history only.
4. **Before opening a PR:** Run `./mvnw verify` (or `mvn verify`) to verify unit tests, Spring Modulith boundaries, ArchUnit rules, `DomainGraphIntegrityTest`, and Testcontainers integration tests.
