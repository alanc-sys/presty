package com.presty.notification.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.presty.identity.IdentityFacade;
import com.presty.identity.IdentityProfileView;
import com.presty.notification.NotificationChannel;
import com.presty.notification.NotificationDeliveryView;
import com.presty.notification.NotificationFacade;
import com.presty.notification.NotificationRequestedEvent;
import com.presty.notification.domain.NotificationDelivery;
import com.presty.notification.persistence.NotificationDeliveryRepository;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.time.BusinessClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Asynchronous, strictly idempotent notification dispatcher backed by {@code notification_deliveries}.
 * Provider failures are captured as {@code FAILED} records and never propagate or roll back domain mutations.
 */
@Service
public class NotificationDispatcherService implements NotificationFacade {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcherService.class);

    private final NotificationDeliveryRepository repository;
    private final IdentityFacade identityFacade;
    private final WhatsAppSenderPort whatsAppSender;
    private final EmailSenderPort emailSender;
    private final PrestyProperties properties;
    private final BusinessClock clock;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNewTx;

    public NotificationDispatcherService(
            NotificationDeliveryRepository repository,
            IdentityFacade identityFacade,
            WhatsAppSenderPort whatsAppSender,
            EmailSenderPort emailSender,
            PrestyProperties properties,
            BusinessClock clock,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.repository = repository;
        this.identityFacade = identityFacade;
        this.whatsAppSender = whatsAppSender;
        this.emailSender = emailSender;
        this.properties = properties;
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNotificationRequested(NotificationRequestedEvent event) {
        try {
            dispatch(event);
        } catch (Exception ex) {
            log.warn("Async notification dispatch failed safely for key {}: {}",
                    event.deduplicationKey(), ex.getMessage());
        }
    }

    @Override
    public NotificationDeliveryView dispatch(NotificationRequestedEvent event) {
        Optional<NotificationDeliveryView> existing = findByDeduplicationKey(event.deduplicationKey());
        if (existing.isPresent()) {
            return existing.get();
        }

        IdentityProfileView recipient = identityFacade.getIdentityProfile(event.recipientUserId());
        String destination = resolveDestination(recipient, event.channel());
        boolean missingDestination = destination == null || destination.isBlank();
        String persistedDestination = missingDestination ? "MISSING_" + event.channel().name() : destination.trim();
        String payloadJson = serializePayload(event);

        UUID deliveryId;
        try {
            deliveryId = requiresNewTx.execute(status -> {
                NotificationDelivery pending = NotificationDelivery.createPending(
                        UUID.randomUUID(),
                        event.recipientUserId(),
                        event.channel(),
                        event.eventType().trim(),
                        event.deduplicationKey().trim(),
                        persistedDestination,
                        payloadJson,
                        clock.now()
                );
                repository.saveAndFlush(pending);
                return pending.getId();
            });
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            return findByDeduplicationKey(event.deduplicationKey())
                    .orElseThrow(() -> concurrentDuplicate);
        }

        if (missingDestination) {
            return updateDelivery(deliveryId, d -> d.markSkipped(
                    "Recipient has no destination configured for channel " + event.channel(), clock.now()
            ));
        }

        if (!isChannelEnabled(event.channel())) {
            return updateDelivery(deliveryId, d -> d.markSkipped(
                    "Channel " + event.channel() + " is disabled by configuration", clock.now()
            ));
        }

        try {
            String providerMessageId = switch (event.channel()) {
                case WHATSAPP -> whatsAppSender.send(persistedDestination, event.eventType(), event.payload());
                case EMAIL -> emailSender.send(persistedDestination, event.eventType(), event.payload());
            };
            Instant sentAt = clock.now();
            return updateDelivery(deliveryId, d -> d.markSent(providerMessageId, sentAt));
        } catch (Exception ex) {
            log.warn("Notification provider failure for delivery {} ({}): {}",
                    deliveryId, event.channel(), ex.getMessage());
            String errorMessage = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            Instant failedAt = clock.now();
            return updateDelivery(deliveryId, d -> d.markFailed(errorMessage, failedAt));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<NotificationDeliveryView> findByDeduplicationKey(String deduplicationKey) {
        return repository.findByDeduplicationKey(deduplicationKey)
                .map(NotificationDelivery::toView);
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationDeliveryView> findByRecipientUserId(UUID recipientUserId) {
        return repository.findByRecipientUserIdOrderByCreatedAtDesc(recipientUserId)
                .stream()
                .map(NotificationDelivery::toView)
                .toList();
    }

    private NotificationDeliveryView updateDelivery(UUID deliveryId, java.util.function.Consumer<NotificationDelivery> mutator) {
        return requiresNewTx.execute(status -> {
            NotificationDelivery delivery = repository.findById(deliveryId).orElseThrow();
            mutator.accept(delivery);
            repository.saveAndFlush(delivery);
            return delivery.toView();
        });
    }

    private boolean isChannelEnabled(NotificationChannel channel) {
        return switch (channel) {
            case WHATSAPP -> properties.integrations().notifications().whatsappEnabled();
            case EMAIL -> properties.integrations().notifications().emailEnabled();
        };
    }

    private static String resolveDestination(IdentityProfileView recipient, NotificationChannel channel) {
        return switch (channel) {
            case WHATSAPP -> recipient.phone();
            case EMAIL -> recipient.email();
        };
    }

    private String serializePayload(NotificationRequestedEvent event) {
        try {
            return objectMapper.writeValueAsString(event.payload());
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize notification payload for key {}: {}", event.deduplicationKey(), ex.getMessage());
            return "{}";
        }
    }
}
