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
  - "PUT /api/v1/kyc/profile"
  - "GET /api/v1/admin/kyc/pending"
  - "POST /api/v1/admin/users/{id}/verify"
  - "POST /api/v1/admin/users/{id}/reject"
  - "POST /api/v1/admin/users/{id}/ban"
  - "POST /api/v1/admin/users/{id}/unban"
invariants:
  - "Global user identity is unique by email and document_number to enable cross-lender credit visibility"
  - "Borrowers cannot request loans until KYC status is VERIFIED and account is not BANNED"
  - "MVP authentication uses internal JWT (access + refresh); OAuth2 social login is deferred while keeping password_hash nullable for future providers"
code_refs: []
---

# Domain: `identity`

Manages user authentication, global identity, basic KYC verification workflow, and platform-level bans.

## Connections
- Uses [[shared]] for configuration, clock, and RFC 7807 error handling.
- Referenced by [[lender]], [[loan]], [[payment]], and [[creditprofile]].

## Fixes & Improvements Log
- _No changes recorded yet._
