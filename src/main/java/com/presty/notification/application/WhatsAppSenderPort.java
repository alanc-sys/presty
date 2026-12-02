package com.presty.notification.application;

import java.util.Map;

/**
 * Outbound port for WhatsApp Business Cloud API message delivery.
 */
public interface WhatsAppSenderPort {

    String send(String phoneNumber, String eventType, Map<String, Object> payload);
}
