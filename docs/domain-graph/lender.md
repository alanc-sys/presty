---
id: lender
type: domain
status: planned
owner_package: com.presty.lender
connects_to:
  - shared
  - identity
endpoints:
  - "GET /api/v1/lender/settings"
  - "PUT /api/v1/lender/settings"
  - "GET /api/v1/lender/borrowers"
  - "POST /api/v1/lender/borrowers"
  - "PATCH /api/v1/lender/borrowers/{userId}"
invariants:
  - "Public lender self-registration is disabled in MVP (presty.lender.public-registration-enabled=false)"
  - "lender_borrowers enforces UNIQUE (lender_id, borrower_user_id) for N:M multi-lender readiness"
  - "Allowed payment frequencies are stored in 1NF-normalized lender_allowed_frequencies (lender_id, frequency)"
  - "A local BLOCKED status in lender_borrowers prevents new loans with that lender and negatively impacts cross-lender credit score"
code_refs: []
---

# Domain: `lender`

Manages lender accounts, default lending rules (`lender_settings`, `lender_allowed_frequencies`), and per-lender borrower relationships (`lender_borrowers`).

## Connections
- Depends on [[identity]] for user verification state and [[shared]].
- Consumed by [[loan]], [[creditprofile]], and [[portfolio]].

## Fixes & Improvements Log
- `V1__init_schema.sql`: Normalized lender allowed frequencies into dedicated `lender_allowed_frequencies` table (1NF-3NF).

