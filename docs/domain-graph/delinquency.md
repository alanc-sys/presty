---
id: delinquency
type: domain
status: implemented
owner_package: com.presty.delinquency
connects_to:
  - shared
  - identity
  - lender
  - loan
  - ledger
endpoints:
  - "POST /api/v1/loans/{id}/installments/{instId}/waive-late-fee"
  - "POST /api/v1/admin/delinquency/run"
invariants:
  - "Daily accrual job runs at 00:05 America/Argentina/Buenos_Aires using LocalDate calendar comparisons (today > due_date + grace_days)"
  - "late_fee_accruals enforces UNIQUE (installment_id, accrual_date) so repeated runs on the same day are strictly idempotent"
  - "Every accrual and manual waiver acquires SELECT ... FOR UPDATE on the target Loan and appends an immutable entry in ledger_entries"
code_refs:
  - com.presty.delinquency.DelinquencyRunResult
  - com.presty.delinquency.LateFeeWaiverView
  - com.presty.delinquency.domain.LateFeeAccrual
  - com.presty.delinquency.persistence.LateFeeAccrualRepository
  - com.presty.delinquency.application.DelinquencyService
  - com.presty.delinquency.scheduler.LateFeeScheduler
  - com.presty.delinquency.api.DelinquencyController
---

# Domain: `delinquency`

Manages overdue installment detection, idempotent daily late-fee accrual, and manual lender late-fee waivers.

## Connections
- Reads/locks overdue installments in [[loan]] (`LoanFacade`), verifies lender ownership on waivers via [[lender]] (`LenderFacade`) and [[identity]], and writes `LATE_FEE_ACCRUED` / `LATE_FEE_WAIVED` entries via [[ledger]] (`LedgerFacade`).
- Anchored to `America/Argentina/Buenos_Aires` via [[shared]] `BusinessClock`.

## Fixes & Improvements Log
- `Ticket #8`: Implemented idempotent per-loan transactional daily late-fee accrual (`LateFeeScheduler` 00:05 Buenos Aires + admin trigger) and manual lender waivers with `Idempotency-Key` and immutable ledger entries.
