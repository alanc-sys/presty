---
id: creditprofile
type: domain
status: planned
owner_package: com.presty.creditprofile
connects_to:
  - shared
  - identity
  - lender
  - loan
endpoints:
  - "GET /api/v1/credit-profiles/{userId}"
  - "GET /api/v1/credit-profiles/me"
invariants:
  - "CreditScoreCalculator lives in pure Java (domain.engine) and produces an explainable deterministic internal Presty score bounded to [0, 1000]"
  - "Profile aggregates cross-lender history (total/active/paid loans, on-time installment ratio, active overdue counts, and active lender blocks) without exposing other lenders' identities"
  - "Strict relationship-scoped access: borrowers may view their own profile; lenders may only view credit profiles of users with an existing lender_borrowers link (PENDING_VERIFICATION, ACTIVE, or BLOCKED)"
  - "External BCRA Central de Deudores data is returned as a separate cached bureau block (bcra_credit_reports, configurable TTL default 24h) and degrades gracefully (UNAVAILABLE/NOT_FOUND) without failing profile retrieval or altering the internal score"
code_refs: []
---

# Domain: `creditprofile`

Computes real-time cross-lender borrower credit profiles and transparent deterministic internal credit scores (`0–1000`) with factor breakdowns, enriched with an optional cached **BCRA Central de Deudores** external risk report.

## Connections
- Reads user identity/document data from [[identity]], relationship access control and local lender block counts from [[lender]], and loan/installment performance from [[loan]].
- Uses [[shared]] for `PrestyProperties` (BCRA enabled flag and cache TTL) and `BusinessClock`.

## Fixes & Improvements Log
- `V2__bridge_model_and_integrations.sql`: Added `bcra_credit_reports` cache table and documented strict relationship-scoped access control plus graceful BCRA degradation.
