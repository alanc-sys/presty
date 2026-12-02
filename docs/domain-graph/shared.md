---
id: shared
type: domain
status: implemented
owner_package: com.presty.shared
connects_to: []
endpoints: []
invariants:
  - "Currency fixed to ARS and business calendar anchored to America/Argentina/Buenos_Aires via injectable BusinessClock"
  - "All monetary operations use BigDecimal with HALF_UP rounding; float and double are forbidden"
  - "All API error responses follow RFC 7807 ProblemDetail"
  - "Idempotency keys are scoped by (idempotency_key, user_id, endpoint) and reject payload mismatches with HTTP 409"
code_refs:
  - com.presty.shared.money.MoneyUtils
  - com.presty.shared.time.BusinessClock
  - com.presty.shared.config.PrestyProperties
  - com.presty.shared.config.SharedConfig
  - com.presty.shared.config.OpenApiConfig
  - com.presty.shared.storage.FileStoragePort
  - com.presty.shared.storage.NoOpFileStorageAdapter
  - com.presty.shared.error.PrestyException
  - com.presty.shared.error.BusinessRuleException
  - com.presty.shared.error.ResourceNotFoundException
  - com.presty.shared.error.ConflictException
  - com.presty.shared.error.ForbiddenOperationException
  - com.presty.shared.error.UnauthorizedException
  - com.presty.shared.error.GlobalExceptionHandler
  - com.presty.shared.idempotency.IdempotencyKeyId
  - com.presty.shared.idempotency.IdempotencyRecord
  - com.presty.shared.idempotency.IdempotencyRecordRepository
  - com.presty.shared.idempotency.IdempotencyResult
  - com.presty.shared.idempotency.IdempotencyService
---

# Domain: `shared` (Shared Kernel)

Cross-cutting technical building blocks exposed as an `OPEN` Spring Modulith module.

## Implemented Components
- `MoneyUtils` — exact `BigDecimal` scaling (`MONEY_SCALE=2`, `RATE_SCALE=6`, `HALF_UP`), `compareTo` comparisons, `min`, and `sum`.
- `BusinessClock` — injectable `Clock` pinned to `America/Argentina/Buenos_Aires` with fixed test factories.
- `PrestyProperties` & `OpenApiConfig` — validated `@ConfigurationProperties(prefix = "presty")` and Swagger Bearer JWT configuration.
- `IdempotencyService` — PostgreSQL-backed SHA-256 request deduplication (`idempotency_keys`) with replay and HTTP 409 mismatch detection.
- `FileStoragePort` / `NoOpFileStorageAdapter` — storage abstraction prepared for future S3/R2 integration.
- `GlobalExceptionHandler` — centralized RFC 7807 `ProblemDetail` mapping for domain, validation, persistence, and security errors.

## Fixes & Improvements Log
- `Ticket #3`: Implemented full Shared Kernel (`MoneyUtils`, `BusinessClock`, `PrestyProperties`, `OpenApiConfig`, `FileStoragePort`, RFC 7807 `GlobalExceptionHandler`, and PostgreSQL-backed `IdempotencyService`).
- `V2__bridge_model_and_integrations.sql`: Extended `PrestyProperties` with configurable Bridge guardrails (`maxPendingVerificationsPerBorrower`, `rejectionCooldownDays`) and external integration toggles (`bcra`, `ocr`, `notifications`).
