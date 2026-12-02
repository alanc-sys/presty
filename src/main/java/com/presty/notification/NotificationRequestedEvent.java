package com.presty.notification;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Domain event published by upstream modules (lender, loan, payment, delinquency, portfolio)
 * to trigger an asynchronous, strictly idempotent external notification after transaction commit.
 */
public record NotificationRequestedEvent(
        UUID recipientUserId,
        NotificationChannel channel,
        String eventType,
        String deduplicationKey,
        Map<String, Object> payload
) {

    public NotificationRequestedEvent {
        Objects.requireNonNull(recipientUserId, "recipientUserId must not be null");
        Objects.requireNonNull(channel, "channel must not be null");
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("eventType must not be blank");
        }
        if (deduplicationKey == null || deduplicationKey.isBlank()) {
            throw new IllegalArgumentException("deduplicationKey must not be blank");
        }
        if (deduplicationKey.length() > 160) {
            throw new IllegalArgumentException("deduplicationKey must not exceed 160 characters");
        }
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }
}
