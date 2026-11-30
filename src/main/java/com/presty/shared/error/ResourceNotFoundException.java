package com.presty.shared.error;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Signals that a requested domain resource does not exist (HTTP 404 Not Found).
 */
public class ResourceNotFoundException extends PrestyException {

    public ResourceNotFoundException(String errorCode, String message) {
        super(HttpStatus.NOT_FOUND, errorCode, "Resource not found", message, Map.of());
    }
}
