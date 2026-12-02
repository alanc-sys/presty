package com.presty.notification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public cross-module facade for idempotent notification dispatch and delivery lookup.
 * Implementations guarantee that external provider outages never throw or roll back caller transactions.
 */
public interface NotificationFacade {

    NotificationDeliveryView dispatch(NotificationRequestedEvent event);

    Optional<NotificationDeliveryView> findByDeduplicationKey(String deduplicationKey);

    List<NotificationDeliveryView> findByRecipientUserId(UUID recipientUserId);
}
