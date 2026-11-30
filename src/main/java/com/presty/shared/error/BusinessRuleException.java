package com.presty.shared.error;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Signals a domain invariant or business rule violation (HTTP 422 Unprocessable Entity).
 */
public class BusinessRuleException extends PrestyException {

    public BusinessRuleException(String errorCode, String message) {
        this(errorCode, message, Map.of());
    }

    public BusinessRuleException(String errorCode, String message, Map<String, Object> properties) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, errorCode, "Business rule violation", message, properties);
    }
}
