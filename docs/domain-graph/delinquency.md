---
id: delinquency
type: domain
status: planned
owner_package: com.presty.delinquency
connects_to:
  - shared
  - loan
  - ledger
endpoints:
  - "POST /api/v1/loans/{id}/installments/{instId}/waive-late-fee"
  - "POST /api/v1/admin/delinquency/run"
invariants:
  - "Daily accrual job runs at 00:05 America/Argentina/Buenos_Aires using LocalDate calendar comparisons (today > due_date + grace_days)"
  - "late_fee_accruals enforces UNIQUE (installment_id, accrual_date) so repeated runs on the same day are strictly idempotent"
  - "Every accrual and manual waiver acquires SELECT ... FOR UPDATE on the target Loan and appends an immutable entry in ledger_entries"
code_refs: []
---

# Domain: `delinquency`

Manages overdue installment detection, idempotent daily late-fee accrual, and manual lender late-fee waivers.

## Connections
- Reads/locks overdue installments in [[loan]] and writes `LATE_FEE_ACCRUED` / `LATE_FEE_WAIVED` entries via [[ledger]].
- Anchored to `America/Argentina/Buenos_Aires` via [[shared]] `BusinessClock`.

## Fixes & Improvements Log
- _No changes recorded yet._
