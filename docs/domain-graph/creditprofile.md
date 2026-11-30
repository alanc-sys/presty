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
invariants:
  - "CreditScoreCalculator lives in pure Java (domain.engine) and produces an explainable deterministic score bounded to [0, 1000]"
  - "Profile aggregates cross-lender history (total/active/paid loans, on-time installment ratio, active overdue counts, and active lender blocks)"
code_refs: []
---

# Domain: `creditprofile`

Computes real-time cross-lender borrower credit profiles and transparent deterministic credit scores (`0–1000`) with factor breakdowns.

## Connections
- Reads user identity/KYC state from [[identity]], local lender block counts from [[lender]], and loan/installment performance from [[loan]].

## Fixes & Improvements Log
- _No changes recorded yet._
