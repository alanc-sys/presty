---
id: notification
type: domain
status: planned
owner_package: com.presty.notification
connects_to:
  - shared
  - identity
endpoints: []
invariants:
  - "All external notifications (WhatsApp Business Cloud API, transactional Email) execute asynchronously via Spring Modulith domain events after transaction commit and never inside financial locks"
  - "Third-party provider outages must never fail or roll back domain mutations in lender, loan, payment, or delinquency"
  - "notification_deliveries enforces UNIQUE (deduplication_key) so retries and scheduled reminders are strictly idempotent"
code_refs: []
---

# Domain: `notification`

Event-driven asynchronous notification dispatcher supporting **WhatsApp** and **Email** channels for invitations, per-lender verification decisions, loan approvals, payment confirmations, upcoming due reminders, and delinquency alerts.

## Connections
- Uses [[shared]] for configuration (`presty.integrations.notifications.*`), clock, and error handling.
- Reads recipient contact info (`phone`, `email`) from [[identity]].
- Subscribes asynchronously to domain events emitted by [[lender]], [[loan]], [[payment]], [[delinquency]], and [[portfolio]].

## Fixes & Improvements Log
- `V2__bridge_model_and_integrations.sql`: Added `notification` domain module and `notification_deliveries` idempotent outbox/delivery log table.
