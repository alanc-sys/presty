---
id: payment
type: domain
status: implemented
owner_package: com.presty.payment
connects_to:
  - shared
  - identity
  - lender
  - loan
  - ledger
endpoints:
  - "POST /api/v1/loans/{id}/payments/report"
  - "POST /api/v1/loans/{id}/payments"
  - "POST /api/v1/payments/{id}/confirm"
  - "POST /api/v1/payments/{id}/reject"
  - "POST /api/v1/payments/{id}/reverse"
  - "GET /api/v1/payments/{id}/receipt-analysis"
invariants:
  - "PaymentWaterfallEngine lives in pure Java (domain.engine) and allocates strictly: Late Fee -> Interest -> Principal from oldest unpaid installment"
  - "Overpayments exceeding total remaining loan debt are rejected with HTTP 422 reporting the exact payoff balance"
  - "Payment confirmation and reversal acquire a pessimistic SELECT ... FOR UPDATE lock on the target Loan and enforce Idempotency-Key"
  - "Reversals are strictly LIFO: only the most recent CONFIRMED payment of a loan may be reversed, using exact payment_allocations and compensating ledger entries"
  - "Async AI receipt OCR (payment_receipt_analyses) runs strictly outside financial locks as a verification assistant (extracting amount, date, CBU/CVU destination, reference code, and flagging mismatches or duplicate references); it never auto-confirms payments or mutates ledger_entries"
code_refs:
  - com.presty.payment.PaymentStatus
  - com.presty.payment.PaymentMethod
  - com.presty.payment.ReceiptAnalysisStatus
  - com.presty.payment.PaymentAllocationView
  - com.presty.payment.PaymentView
  - com.presty.payment.ReceiptAnalysisView
  - com.presty.payment.domain.Payment
  - com.presty.payment.domain.PaymentAllocation
  - com.presty.payment.domain.PaymentReceiptAnalysis
  - com.presty.payment.domain.engine.OpenInstallmentSnapshot
  - com.presty.payment.domain.engine.AllocationSlice
  - com.presty.payment.domain.engine.WaterfallAllocationPlan
  - com.presty.payment.domain.engine.OverpaymentException
  - com.presty.payment.domain.engine.PaymentWaterfallEngine
  - com.presty.payment.persistence.PaymentRepository
  - com.presty.payment.persistence.PaymentAllocationRepository
  - com.presty.payment.persistence.PaymentReceiptAnalysisRepository
  - com.presty.payment.application.PaymentConfig
  - com.presty.payment.application.PaymentService
  - com.presty.payment.api.PaymentController
---

# Domain: `payment`

Handles borrower payment reporting (`PENDING_VERIFICATION`), async AI receipt OCR assistance (`payment_receipt_analyses`), lender direct/confirmed payments, waterfall allocation, and LIFO payment reversals.

## Connections
- Locks and updates installments/loans via [[loan]] (`LoanFacade`) and verifies lender ownership via [[lender]] (`LenderFacade`).
- Writes immutable payment and reversal entries via [[ledger]] (`LedgerFacade`).
- Uses [[identity]] for actor auditing and [[shared]] for `Idempotency-Key`, `FileStoragePort`, and `MoneyUtils`.
- Indirectly drives [[creditprofile]] punctuality metrics and [[portfolio]] collections.
- Emits domain events consumed asynchronously by [[notification]].

## Fixes & Improvements Log
- `V2__bridge_model_and_integrations.sql`: Added `payment_receipt_analyses` table for asynchronous AI OCR receipt verification assistance without auto-confirming financial mutations.
- `Ticket #8`: Implemented full `payment` module (pure `PaymentWaterfallEngine`, HTTP 422 overpayment guard, `SELECT ... FOR UPDATE` + `Idempotency-Key` confirmations, strict LIFO reversals with 1:1 `reference_entry_id` ledger links, and async OCR receipt analysis scaffolding).
