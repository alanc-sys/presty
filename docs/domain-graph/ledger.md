---
id: ledger
type: domain
status: implemented
owner_package: com.presty.ledger
connects_to:
  - shared
endpoints: []
invariants:
  - "ledger_entries is strictly append-only; UPDATE and DELETE operations are forbidden"
  - "Only com.presty.ledger may access LedgerEntryRepository (enforced by ArchUnit)"
  - "Every financial correction is recorded as a compensating entry (REVERSAL_*, LATE_FEE_WAIVED) referencing the original entry when applicable"
  - "Reconciliation invariant: SUM(ledger_entries.amount) for a loan must always equal the sum of open installment balances"
code_refs:
  - com.presty.ledger.LedgerEntryType
  - com.presty.ledger.LedgerEntryView
  - com.presty.ledger.LedgerEntryCommand
  - com.presty.ledger.LedgerFacade
  - com.presty.ledger.domain.LedgerEntry
  - com.presty.ledger.persistence.LedgerEntryRepository
  - com.presty.ledger.application.LedgerService
---

# Domain: `ledger`

Immutable financial source of truth for all loan balance changes (disbursements, payment allocations, late-fee accruals, waivers, and reversals).

## Connections
- Uses [[shared]] for `BigDecimal` money utilities and clock.
- Invoked exclusively via public `LedgerFacade` by [[loan]], [[payment]], and [[delinquency]], and queried by [[portfolio]].

## Fixes & Improvements Log
- `Ticket #7`: Implemented append-only `LedgerEntry` entity, ArchUnit-protected `LedgerEntryRepository`, and `LedgerFacade`/`LedgerService` with atomic `balance_after` calculation and negative-balance protection.
