---
id: loan
type: domain
status: in_progress
owner_package: com.presty.loan
connects_to:
  - shared
  - identity
  - lender
  - ledger
endpoints:
  - "POST /api/v1/loans/simulate"
  - "POST /api/v1/loans/requests"
  - "POST /api/v1/loans"
  - "POST /api/v1/loans/{id}/approve"
  - "POST /api/v1/loans/{id}/reject"
  - "POST /api/v1/loans/{id}/cancel"
  - "GET /api/v1/loans"
  - "GET /api/v1/loans/{id}"
  - "GET /api/v1/loans/{id}/installments"
  - "GET /api/v1/loans/{id}/ledger"
invariants:
  - "Borrowers must be globally ACTIVE in identity and verified (ACTIVE) in lender_borrowers for the target lender (respecting assigned credit_limit if set) before requesting or receiving a loan"
  - "Only ADMIN-APPROVED active lenders may approve or disburse loans"
  - "Simulation terms come from lender_settings and are frozen as an immutable snapshot on PENDING_APPROVAL requests"
  - "Lender approval accepts and disburses the exact simulated terms without editing rates or installments; otherwise the request must be rejected"
  - "Amortization strategies (FLAT_SIMPLE, FRENCH_AMORTIZATION) live in pure Java under domain.engine with zero Spring/JPA imports"
  - "SUM(installments.principal_due) must equal loan.principal_amount exactly, absorbing rounding residuals in the final installment"
  - "Supports WEEKLY (/4), BIWEEKLY (/2), and MONTHLY (/1) frequencies with explicit monthly-to-period rate conversion; loan_product_id remains nullable for future product catalog support"
code_refs:
  - com.presty.loan.domain.InterestType
  - com.presty.loan.domain.PaymentFrequency
  - com.presty.loan.domain.engine.ScheduleRequest
  - com.presty.loan.domain.engine.ScheduledInstallment
  - com.presty.loan.domain.engine.AmortizationSchedule
  - com.presty.loan.domain.engine.InterestCalculationStrategy
  - com.presty.loan.domain.engine.FlatSimpleInterestStrategy
  - com.presty.loan.domain.engine.FrenchAmortizationStrategy
  - com.presty.loan.domain.engine.LoanScheduleCalculator
---

# Domain: `loan`

Owns loan simulation, pure amortization schedule generation, frozen loan requests, lender approval/disbursement, and installment lifecycle.

## Connections
- Validates global user status via [[identity]] and lender approval, default terms, and verified `lender_borrowers` eligibility/credit limits via [[lender]].
- Records `DISBURSEMENT` entries through [[ledger]] upon approval/direct creation.
- Mutated under `SELECT ... FOR UPDATE` lock by [[payment]] and [[delinquency]].
- Read by [[creditprofile]] and [[portfolio]].
- Emits domain events consumed asynchronously by [[notification]].

## Fixes & Improvements Log
- `V2__bridge_model_and_integrations.sql`: Aligned loan origination eligibility with two-step Bridge flow (lender must be `APPROVED` and borrower must be verified `ACTIVE` in `lender_borrowers` with `credit_limit` enforcement).
- `Ticket #4`: Implemented pure Java amortization engines (`FlatSimpleInterestStrategy`, `FrenchAmortizationStrategy`, `LoanScheduleCalculator`) with exact `BigDecimal` math, zero-rate support, and final-installment residual absorption.
