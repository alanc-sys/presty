package com.presty.shared.error;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Signals an authenticated actor attempting a forbidden domain operation (HTTP 403 Forbidden).
 */
public class ForbiddenOperationException extends PrestyException {

    public ForbiddenOperationException(String errorCode, String message) {
        super(HttpStatus.FORBIDDEN, errorCode, "Forbidden operation", message, Map.of());
    }
}
