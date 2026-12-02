package com.presty.notification;

import java.time.Instant;
import java.util.UUID;

/**
 * Public read projection of a persisted notification delivery record.
 */
public record NotificationDeliveryView(
        UUID id,
        UUID recipientUserId,
        NotificationChannel channel,
        String eventType,
        String deduplicationKey,
        String destination,
        NotificationStatus status,
        String providerMessageId,
        int attemptCount,
        String lastError,
        Instant sentAt,
        Instant createdAt,
        Instant updatedAt
) {
}
