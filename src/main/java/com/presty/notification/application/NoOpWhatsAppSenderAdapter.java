package com.presty.notification.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Safe default NoOp WhatsApp adapter for local/MVP environments without external credentials.
 */
@Component
public class NoOpWhatsAppSenderAdapter implements WhatsAppSenderPort {

    private static final Logger log = LoggerFactory.getLogger(NoOpWhatsAppSenderAdapter.class);

    @Override
    public String send(String phoneNumber, String eventType, Map<String, Object> payload) {
        String messageId = "noop-wa-" + UUID.randomUUID();
        log.info("NoOp WhatsApp message [{}] eventType={} to={}", messageId, eventType, phoneNumber);
        return messageId;
    }
}
