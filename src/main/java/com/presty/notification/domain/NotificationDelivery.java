package com.presty.notification.domain;

import com.presty.notification.NotificationChannel;
import com.presty.notification.NotificationDeliveryView;
import com.presty.notification.NotificationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "notification_deliveries")
public class NotificationDelivery {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "recipient_user_id", nullable = false, updatable = false)
    private UUID recipientUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", length = 20, nullable = false, updatable = false)
    private NotificationChannel channel;

    @Column(name = "event_type", length = 60, nullable = false, updatable = false)
    private String eventType;

    @Column(name = "deduplication_key", length = 160, nullable = false, unique = true, updatable = false)
    private String deduplicationKey;

    @Column(name = "destination", length = 255, nullable = false)
    private String destination;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload_json", columnDefinition = "jsonb", nullable = false)
    private String payloadJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private NotificationStatus status;

    @Column(name = "provider_message_id", length = 160)
    private String providerMessageId;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NotificationDelivery() {
    }

    public static NotificationDelivery createPending(
            UUID id,
            UUID recipientUserId,
            NotificationChannel channel,
            String eventType,
            String deduplicationKey,
            String destination,
            String payloadJson,
            Instant now
    ) {
        NotificationDelivery delivery = new NotificationDelivery();
        delivery.id = Objects.requireNonNull(id, "id must not be null");
        delivery.recipientUserId = Objects.requireNonNull(recipientUserId, "recipientUserId must not be null");
        delivery.channel = Objects.requireNonNull(channel, "channel must not be null");
        delivery.eventType = Objects.requireNonNull(eventType, "eventType must not be null");
        delivery.deduplicationKey = Objects.requireNonNull(deduplicationKey, "deduplicationKey must not be null");
        delivery.destination = Objects.requireNonNull(destination, "destination must not be null");
        delivery.payloadJson = Objects.requireNonNull(payloadJson, "payloadJson must not be null");
        delivery.status = NotificationStatus.PENDING;
        delivery.attemptCount = 0;
        delivery.createdAt = Objects.requireNonNull(now, "now must not be null");
        delivery.updatedAt = now;
        return delivery;
    }

    public void markSent(String providerMessageId, Instant now) {
        this.attemptCount++;
        this.status = NotificationStatus.SENT;
        this.providerMessageId = providerMessageId;
        this.lastError = null;
        this.sentAt = now;
        this.updatedAt = now;
    }

    public void markFailed(String errorMessage, Instant now) {
        this.attemptCount++;
        this.status = NotificationStatus.FAILED;
        this.lastError = errorMessage;
        this.updatedAt = now;
    }

    public void markSkipped(String reason, Instant now) {
        this.status = NotificationStatus.SKIPPED;
        this.lastError = reason;
        this.updatedAt = now;
    }

    public NotificationDeliveryView toView() {
        return new NotificationDeliveryView(
                id,
                recipientUserId,
                channel,
                eventType,
                deduplicationKey,
                destination,
                status,
                providerMessageId,
                attemptCount,
                lastError,
                sentAt,
                createdAt,
                updatedAt
        );
    }

    public UUID getId() {
        return id;
    }

    public String getDeduplicationKey() {
        return deduplicationKey;
    }

    public NotificationStatus getStatus() {
        return status;
    }
}
