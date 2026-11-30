---
id: payment
type: domain
status: planned
owner_package: com.presty.payment
connects_to:
  - shared
  - identity
  - loan
  - ledger
endpoints:
  - "POST /api/v1/loans/{id}/payments/report"
  - "POST /api/v1/loans/{id}/payments"
  - "POST /api/v1/payments/{id}/confirm"
  - "POST /api/v1/payments/{id}/reject"
  - "POST /api/v1/payments/{id}/reverse"
invariants:
  - "PaymentWaterfallEngine lives in pure Java (domain.engine) and allocates strictly: Late Fee -> Interest -> Principal from oldest unpaid installment"
  - "Overpayments exceeding total remaining loan debt are rejected with HTTP 422 reporting the exact payoff balance"
  - "Payment confirmation and reversal acquire a pessimistic SELECT ... FOR UPDATE lock on the target Loan and enforce Idempotency-Key"
  - "Reversals are strictly LIFO: only the most recent CONFIRMED payment of a loan may be reversed, using exact payment_allocations and compensating ledger entries"
code_refs: []
---

# Domain: `payment`

Handles borrower payment reporting (`PENDING_VERIFICATION`), lender direct/confirmed payments, waterfall allocation, and LIFO payment reversals.

## Connections
- Locks and updates installments/loans via [[loan]].
- Writes immutable payment and reversal entries via [[ledger]].
- Uses [[identity]] for actor auditing and [[shared]] for `Idempotency-Key` and `MoneyUtils`.
- Indirectly drives [[creditprofile]] punctuality metrics and [[portfolio]] collections.

## Fixes & Improvements Log
- _No changes recorded yet._
