package com.presty.notification.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.presty.identity.DocumentType;
import com.presty.identity.IdentityFacade;
import com.presty.identity.IdentityProfileView;
import com.presty.identity.UserRole;
import com.presty.identity.UserStatus;
import com.presty.notification.NotificationChannel;
import com.presty.notification.NotificationDeliveryView;
import com.presty.notification.NotificationRequestedEvent;
import com.presty.notification.NotificationStatus;
import com.presty.notification.domain.NotificationDelivery;
import com.presty.notification.persistence.NotificationDeliveryRepository;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.time.BusinessClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationDispatcherServiceTest {

    @Mock
    private NotificationDeliveryRepository repository;

    @Mock
    private IdentityFacade identityFacade;

    @Mock
    private WhatsAppSenderPort whatsAppSender;

    @Mock
    private EmailSenderPort emailSender;

    @Mock
    private PlatformTransactionManager transactionManager;

    private final Map<UUID, NotificationDelivery> storeById = new HashMap<>();
    private final Map<String, NotificationDelivery> storeByKey = new HashMap<>();
    private final BusinessClock clock = BusinessClock.fixedBuenosAires(LocalDate.of(2026, 6, 15));

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        lenient().when(repository.saveAndFlush(any(NotificationDelivery.class))).thenAnswer(inv -> {
            NotificationDelivery entity = inv.getArgument(0);
            storeById.put(entity.getId(), entity);
            storeByKey.put(entity.getDeduplicationKey(), entity);
            return entity;
        });
        lenient().when(repository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(storeById.get(inv.getArgument(0))));
        lenient().when(repository.findByDeduplicationKey(any(String.class)))
                .thenAnswer(inv -> Optional.ofNullable(storeByKey.get(inv.getArgument(0))));
    }

    @Test
    void recordsSentDeliveryAndDeduplicatesRepeatedDispatch() {
        UUID userId = UUID.randomUUID();
        when(identityFacade.getIdentityProfile(userId)).thenReturn(profile(userId, "user@presty.test", "+5491155551111"));
        when(whatsAppSender.send("+5491155551111", "PAYMENT_CONFIRMED", Map.of("amount", "50000.00")))
                .thenReturn("wamid.12345");

        NotificationDispatcherService service = createService(true, true);
        NotificationRequestedEvent event = new NotificationRequestedEvent(
                userId, NotificationChannel.WHATSAPP, "PAYMENT_CONFIRMED", "pay:1:confirmed:wa",
                Map.of("amount", "50000.00")
        );

        NotificationDeliveryView first = service.dispatch(event);
        NotificationDeliveryView second = service.dispatch(event);

        assertThat(first.status()).isEqualTo(NotificationStatus.SENT);
        assertThat(first.providerMessageId()).isEqualTo("wamid.12345");
        assertThat(first.attemptCount()).isEqualTo(1);
        assertThat(second.id()).isEqualTo(first.id());
        verify(whatsAppSender).send("+5491155551111", "PAYMENT_CONFIRMED", Map.of("amount", "50000.00"));
    }

    @Test
    void isolatesProviderOutagesByRecordingFailedWithoutThrowing() {
        UUID userId = UUID.randomUUID();
        when(identityFacade.getIdentityProfile(userId)).thenReturn(profile(userId, "user@presty.test", "+5491155551111"));
        when(emailSender.send(any(), any(), any())).thenThrow(new RuntimeException("SMTP 503 Service Unavailable"));

        NotificationDispatcherService service = createService(true, true);
        NotificationRequestedEvent event = new NotificationRequestedEvent(
                userId, NotificationChannel.EMAIL, "LOAN_APPROVED", "loan:99:approved:email",
                Map.of("loanId", "99")
        );

        NotificationDeliveryView result = service.dispatch(event);

        assertThat(result.status()).isEqualTo(NotificationStatus.FAILED);
        assertThat(result.attemptCount()).isEqualTo(1);
        assertThat(result.lastError()).contains("SMTP 503 Service Unavailable");
        assertThat(result.sentAt()).isNull();
    }

    @Test
    void marksSkippedWhenChannelDisabledOrPhoneMissing() {
        UUID userId = UUID.randomUUID();
        when(identityFacade.getIdentityProfile(userId)).thenReturn(profile(userId, "user@presty.test", null));

        NotificationDispatcherService disabledService = createService(false, false);
        NotificationDeliveryView disabledEmail = disabledService.dispatch(new NotificationRequestedEvent(
                userId, NotificationChannel.EMAIL, "REMINDER", "rem:1:email", Map.of()
        ));
        assertThat(disabledEmail.status()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(disabledEmail.attemptCount()).isZero();

        NotificationDispatcherService enabledService = createService(true, true);
        NotificationDeliveryView missingPhone = enabledService.dispatch(new NotificationRequestedEvent(
                userId, NotificationChannel.WHATSAPP, "REMINDER", "rem:1:wa", Map.of()
        ));
        assertThat(missingPhone.status()).isEqualTo(NotificationStatus.SKIPPED);
        verify(whatsAppSender, never()).send(any(), any(), any());
        verify(emailSender, never()).send(any(), any(), any());
    }

    private NotificationDispatcherService createService(boolean whatsappEnabled, boolean emailEnabled) {
        PrestyProperties properties = new PrestyProperties(
                "ARS",
                "America/Argentina/Buenos_Aires",
                new PrestyProperties.LenderProperties(false),
                new PrestyProperties.BridgeProperties(3, 30),
                new PrestyProperties.IntegrationsProperties(
                        new PrestyProperties.BcraProperties(false, 24),
                        new PrestyProperties.OcrProperties(false),
                        new PrestyProperties.NotificationsProperties(whatsappEnabled, emailEnabled)
                ),
                new PrestyProperties.SecurityProperties(new PrestyProperties.JwtProperties("secret", 15, 7)),
                new PrestyProperties.BootstrapProperties("admin@presty.test", "secret")
        );
        return new NotificationDispatcherService(
                repository, identityFacade, whatsAppSender, emailSender,
                properties, clock, new ObjectMapper(), transactionManager
        );
    }

    private static IdentityProfileView profile(UUID userId, String email, String phone) {
        return new IdentityProfileView(
                userId, email, "Test User", UserRole.BORROWER, UserStatus.ACTIVE,
                DocumentType.CUIL, "20-33445566-7", phone, "Av. Corrientes 1234", "docs/id.jpg",
                true, Instant.now()
        );
    }
}
