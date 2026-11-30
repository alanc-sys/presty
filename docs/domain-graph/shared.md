---
id: shared
type: domain
status: planned
owner_package: com.presty.shared
connects_to: []
endpoints: []
invariants:
  - "Currency fixed to ARS and business calendar anchored to America/Argentina/Buenos_Aires via injectable BusinessClock"
  - "All monetary operations use BigDecimal with HALF_UP rounding; float and double are forbidden"
  - "All API error responses follow RFC 7807 ProblemDetail"
  - "Idempotency keys are scoped by (idempotency_key, user_id, endpoint)"
code_refs: []
---

# Domain: `shared` (Shared Kernel)

Cross-cutting technical building blocks exposed as an `OPEN` Spring Modulith module.

## Planned Components
- `MoneyUtils` — exact `BigDecimal` scaling, comparison, and rounding helpers.
- `BusinessClock` — injectable `Clock` pinned to `America/Argentina/Buenos_Aires`.
- `IdempotencyService` — request deduplication for financial write endpoints.
- `FileStoragePort` / `NoOpFileStorageAdapter` — storage abstraction prepared for future S3/R2 integration.
- `GlobalExceptionHandler` — centralized RFC 7807 `ProblemDetail` mapping.

## Fixes & Improvements Log
- _No changes recorded yet._
