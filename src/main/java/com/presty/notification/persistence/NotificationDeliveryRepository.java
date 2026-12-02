package com.presty.notification.persistence;

import com.presty.notification.domain.NotificationDelivery;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, UUID> {

    Optional<NotificationDelivery> findByDeduplicationKey(String deduplicationKey);

    List<NotificationDelivery> findByRecipientUserIdOrderByCreatedAtDesc(UUID recipientUserId);
}
