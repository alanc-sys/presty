---
id: creditprofile
type: domain
status: implemented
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
code_refs:
  - com.presty.creditprofile.BcraFetchStatus
  - com.presty.creditprofile.BcraReportView
  - com.presty.creditprofile.CreditProfileFacade
  - com.presty.creditprofile.CreditProfileView
  - com.presty.creditprofile.domain.BcraCreditReport
  - com.presty.creditprofile.domain.engine.CreditMetricsInput
  - com.presty.creditprofile.domain.engine.CreditScoreCalculator
  - com.presty.creditprofile.domain.engine.ScoreBreakdown
  - com.presty.creditprofile.persistence.BcraCreditReportRepository
  - com.presty.creditprofile.application.BcraClientPort
  - com.presty.creditprofile.application.BcraFetchResult
  - com.presty.creditprofile.application.CreditProfileConfig
  - com.presty.creditprofile.application.CreditProfileService
  - com.presty.creditprofile.application.NoOpBcraClientAdapter
  - com.presty.creditprofile.api.CreditProfileController
---

# Domain: `creditprofile`

Computes real-time cross-lender borrower credit profiles and transparent deterministic internal credit scores (`0–1000`) with factor breakdowns, enriched with an optional cached **BCRA Central de Deudores** external risk report.

## Connections
- Reads user identity/document data from [[identity]], relationship access control and local lender block counts from [[lender]], and loan/installment performance from [[loan]].
- Uses [[shared]] for `PrestyProperties` (BCRA enabled flag and cache TTL) and `BusinessClock`.

## Fixes & Improvements Log
- `V2__bridge_model_and_integrations.sql`: Added `bcra_credit_reports` cache table and documented strict relationship-scoped access control plus graceful BCRA degradation.
- Ticket #9: Implemented pure `CreditScoreCalculator` (`0–1000` with transparent factor breakdown and risk bands), `CreditProfileService` enforcing relationship-scoped privacy and cross-lender aggregation without leaking lender identities, cached `bcra_credit_reports` lookup with `NoOpBcraClientAdapter` graceful degradation, and `CreditProfileController`.
