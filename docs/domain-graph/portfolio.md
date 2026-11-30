---
id: portfolio
type: domain
status: planned
owner_package: com.presty.portfolio
connects_to:
  - shared
  - lender
  - loan
  - ledger
endpoints:
  - "GET /api/v1/portfolio/summary"
  - "GET /api/v1/portfolio/upcoming-due"
invariants:
  - "All portfolio totals are scoped strictly by authenticated lender_id"
  - "Read-only reporting module: must never mutate loans, installments, payments, or ledger_entries"
code_refs: []
---

# Domain: `portfolio`

Read-only analytics and dashboard reporting for lenders (capital deployed, principal recovered, interest collected vs. expected, overdue exposure, and upcoming due installments).

## Connections
- Aggregates read-only metrics from [[lender]], [[loan]], and [[ledger]].

## Fixes & Improvements Log
- _No changes recorded yet._
