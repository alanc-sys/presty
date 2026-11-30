package com.presty.shared.error;

import org.springframework.http.HttpStatus;

import java.util.Collections;
import java.util.Map;

/**
 * Base exception for all domain and application errors translated to RFC 7807 ProblemDetail.
 */
public abstract class PrestyException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final String title;
    private final Map<String, Object> properties;

    protected PrestyException(
            HttpStatus status,
            String errorCode,
            String title,
            String message,
            Map<String, Object> properties
    ) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.title = title;
        this.properties = properties == null ? Map.of() : Collections.unmodifiableMap(properties);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getTitle() {
        return title;
    }

    public Map<String, Object> getProperties() {
        return properties;
    }
}
