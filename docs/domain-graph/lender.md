---
id: lender
type: domain
status: planned
owner_package: com.presty.lender
connects_to:
  - shared
  - identity
endpoints:
  - "POST /api/v1/lenders/apply"
  - "GET /api/v1/admin/lenders/pending"
  - "POST /api/v1/admin/lenders"
  - "POST /api/v1/admin/lenders/{id}/approve"
  - "POST /api/v1/admin/lenders/{id}/reject"
  - "POST /api/v1/admin/lenders/{id}/suspend"
  - "GET /api/v1/lenders/directory"
  - "POST /api/v1/lenders/join-by-code"
  - "POST /api/v1/lenders/{lenderId}/verification-requests"
  - "GET /api/v1/lender/settings"
  - "PUT /api/v1/lender/settings"
  - "GET /api/v1/lender/borrowers"
  - "POST /api/v1/lender/borrowers"
  - "POST /api/v1/lender/borrowers/{userId}/verify"
  - "POST /api/v1/lender/borrowers/{userId}/reject"
  - "PATCH /api/v1/lender/borrowers/{userId}"
invariants:
  - "Lenders onboard via self-application (PENDING_APPROVAL) or direct ADMIN creation; only ADMIN-APPROVED active lenders may verify borrowers, appear in the public directory, or originate loans"
  - "Bridge directory (GET /api/v1/lenders/directory) is strictly opt-in (accepts_public_requests=true) and displays transparent lending terms (ranges, frequencies, interest type, monthly rate) with an optional min_credit_score filter"
  - "Private portfolio onboarding supports both unique lender invite_code (entering PENDING_VERIFICATION) and direct linking of already-registered users by email/document_number (optionally ACTIVE immediately with credit_limit)"
  - "lender_borrowers enforces UNIQUE (lender_id, borrower_user_id) and owns per-lender borrower verification lifecycle (PENDING_VERIFICATION, ACTIVE, REJECTED, BLOCKED) with origin tracking (DIRECT, INVITE_LINK, BRIDGE)"
  - "Bridge anti-spam guardrails are configurable via PrestyProperties: max simultaneous PENDING_VERIFICATION requests per borrower (default 5) and post-REJECTED cooldown per lender (default 30 days), bypassed if the lender directly invites/reactivates the borrower"
  - "Allowed payment frequencies are stored in 1NF-normalized lender_allowed_frequencies (lender_id, frequency)"
  - "A local BLOCKED status in lender_borrowers prevents new loans with that lender and negatively impacts cross-lender credit score"
code_refs: []
---

# Domain: `lender`

Manages lender onboarding and `ADMIN` approval (`lenders`), default lending rules (`lender_settings`, `lender_allowed_frequencies`), opt-in Bridge directory visibility, and per-lender borrower verification/portfolio relationships (`lender_borrowers`).

## Connections
- Depends on [[identity]] for unique user identity, documentary profile completeness, and global ban state, and [[shared]] for `PrestyProperties` guardrails.
- Consumed by [[loan]], [[creditprofile]], and [[portfolio]].
- Emits domain events consumed asynchronously by [[notification]] (verification requested, approved, rejected, invite).

## Fixes & Improvements Log
- `V1__init_schema.sql`: Normalized lender allowed frequencies into dedicated `lender_allowed_frequencies` table (1NF-3NF).
- `V2__bridge_model_and_integrations.sql`: Added hybrid Bridge + private portfolio model (`lenders.approval_status`, `invite_code`, `accepts_public_requests`, `lender_settings.min_credit_score`, and per-lender verification states/origin/cooldown on `lender_borrowers`).
