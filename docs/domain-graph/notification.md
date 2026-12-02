---
id: notification
type: domain
status: implemented
owner_package: com.presty.notification
connects_to:
  - shared
  - identity
endpoints: []
invariants:
  - "All external notifications (WhatsApp Business Cloud API, transactional Email) execute asynchronously via Spring Modulith domain events after transaction commit and never inside financial locks"
  - "Third-party provider outages must never fail or roll back domain mutations in lender, loan, payment, or delinquency"
  - "notification_deliveries enforces UNIQUE (deduplication_key) so retries and scheduled reminders are strictly idempotent"
code_refs:
  - com.presty.notification.NotificationChannel
  - com.presty.notification.NotificationDeliveryView
  - com.presty.notification.NotificationFacade
  - com.presty.notification.NotificationRequestedEvent
  - com.presty.notification.NotificationStatus
  - com.presty.notification.domain.NotificationDelivery
  - com.presty.notification.persistence.NotificationDeliveryRepository
  - com.presty.notification.application.EmailSenderPort
  - com.presty.notification.application.NoOpEmailSenderAdapter
  - com.presty.notification.application.NoOpWhatsAppSenderAdapter
  - com.presty.notification.application.NotificationConfig
  - com.presty.notification.application.NotificationDispatcherService
  - com.presty.notification.application.WhatsAppSenderPort
---

# Domain: `notification`

Event-driven asynchronous notification dispatcher supporting **WhatsApp** and **Email** channels for invitations, per-lender verification decisions, loan approvals, payment confirmations, upcoming due reminders, and delinquency alerts.

## Connections
- Uses [[shared]] for configuration (`presty.integrations.notifications.*`), clock, and error handling.
- Reads recipient contact info (`phone`, `email`) from [[identity]].
- Subscribes asynchronously to domain events emitted by [[lender]], [[loan]], [[payment]], [[delinquency]], and [[portfolio]].

## Fixes & Improvements Log
- `V2__bridge_model_and_integrations.sql`: Added `notification` domain module and `notification_deliveries` idempotent outbox/delivery log table.
- Ticket #9: Implemented `NotificationDelivery` entity/repository, `WhatsAppSenderPort`/`EmailSenderPort` with safe `NoOp` adapters, and `NotificationDispatcherService` (`@Async` + `@TransactionalEventListener(AFTER_COMMIT)` + isolated `REQUIRES_NEW` transactions + deduplication by `deduplication_key`).
