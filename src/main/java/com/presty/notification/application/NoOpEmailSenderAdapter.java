package com.presty.notification.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Safe default NoOp Email adapter for local/MVP environments without SMTP/API credentials.
 */
@Component
public class NoOpEmailSenderAdapter implements EmailSenderPort {

    private static final Logger log = LoggerFactory.getLogger(NoOpEmailSenderAdapter.class);

    @Override
    public String send(String emailAddress, String eventType, Map<String, Object> payload) {
        String messageId = "noop-email-" + UUID.randomUUID();
        log.info("NoOp Email message [{}] eventType={} to={}", messageId, eventType, emailAddress);
        return messageId;
    }
}
