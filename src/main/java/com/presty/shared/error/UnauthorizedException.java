package com.presty.shared.error;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Signals invalid authentication credentials or expired/invalid tokens (HTTP 401 Unauthorized).
 */
public class UnauthorizedException extends PrestyException {

    public UnauthorizedException(String errorCode, String message) {
        super(HttpStatus.UNAUTHORIZED, errorCode, "Unauthorized", message, Map.of());
    }
}
