---
id: identity
type: domain
status: planned
owner_package: com.presty.identity
connects_to:
  - shared
endpoints:
  - "POST /api/v1/auth/register"
  - "POST /api/v1/auth/login"
  - "POST /api/v1/auth/refresh"
  - "GET /api/v1/profile/identity"
  - "PUT /api/v1/profile/identity"
  - "POST /api/v1/admin/users/{id}/suspend"
  - "POST /api/v1/admin/users/{id}/ban"
  - "POST /api/v1/admin/users/{id}/unban"
invariants:
  - "Global user identity is unique by email and document_number to enable cross-lender credit visibility"
  - "Global user account status is strictly ACTIVE, SUSPENDED, or BANNED; borrower KYC verification is owned per lender in lender_borrowers rather than by a central ADMIN queue"
  - "Borrowers must complete their reusable documentary profile (document_type, document_number, phone, address, document_file_key) once before requesting verification from any lender"
  - "Access to a borrower's personal documents is strictly scoped to lenders with an existing lender_borrowers relationship (PENDING_VERIFICATION, ACTIVE, or BLOCKED) and the borrower themselves"
  - "MVP authentication uses internal JWT (access + refresh); OAuth2 social login is deferred while keeping password_hash nullable for future providers"
code_refs: []
---

# Domain: `identity`

Manages user authentication, unique global identity, reusable documentary profile (`users.profile_completed_at`), and platform-level suspensions/bans (`ADMIN`).

## Connections
- Uses [[shared]] for configuration, `FileStoragePort`, clock, and RFC 7807 error handling.
- Referenced by [[lender]], [[loan]], [[payment]], [[creditprofile]], and [[notification]].

## Fixes & Improvements Log
- `V2__bridge_model_and_integrations.sql`: Shifted borrower KYC verification from central `ADMIN` queue to per-lender ownership (`lender_borrowers`); narrowed `users.status` to `ACTIVE | SUSPENDED | BANNED` and added `profile_completed_at` and global ban audit columns.
