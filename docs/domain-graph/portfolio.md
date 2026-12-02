---
id: portfolio
type: domain
status: implemented
owner_package: com.presty.portfolio
connects_to:
  - shared
  - identity
  - lender
  - loan
  - ledger
endpoints:
  - "GET /api/v1/portfolio/summary"
  - "GET /api/v1/portfolio/upcoming-due"
invariants:
  - "All portfolio totals are scoped strictly by authenticated lender_id"
  - "Read-only reporting module: must never mutate loans, installments, payments, or ledger_entries"
code_refs:
  - com.presty.portfolio.PortfolioSummaryView
  - com.presty.portfolio.UpcomingDueInstallmentView
  - com.presty.portfolio.application.PortfolioService
  - com.presty.portfolio.api.PortfolioController
---

# Domain: `portfolio`

Read-only analytics and dashboard reporting for lenders (capital deployed, principal recovered, interest collected vs. expected, late fees accrued/collected/waived, overdue exposure, and upcoming due installments).

## Connections
- Uses [[identity]] for `AuthenticatedUser` principal and borrower contact info (`fullName`, `phone`) in upcoming-due lists.
- Aggregates read-only metrics from [[lender]], [[loan]], and [[ledger]].
- Uses [[shared]] for `PrestyProperties`, `BusinessClock`, and `MoneyUtils`.

## Fixes & Improvements Log
- Ticket #9: Implemented strictly read-only `PortfolioService` (`@Transactional(readOnly = true)`) reconciled against the immutable ledger, plus `PortfolioController` (`GET /api/v1/portfolio/summary`, `GET /api/v1/portfolio/upcoming-due`). Added `identity` module dependency for authenticated principal and borrower contact details.
