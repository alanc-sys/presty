package com.presty.shared.error;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Signals a state or uniqueness conflict such as duplicate email/document or idempotency mismatch (HTTP 409 Conflict).
 */
public class ConflictException extends PrestyException {

    public ConflictException(String errorCode, String message) {
        super(HttpStatus.CONFLICT, errorCode, "Conflict", message, Map.of());
    }
}
