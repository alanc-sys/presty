package com.presty.notification.application;

import java.util.Map;

/**
 * Outbound port for transactional Email delivery.
 */
public interface EmailSenderPort {

    String send(String emailAddress, String eventType, Map<String, Object> payload);
}
