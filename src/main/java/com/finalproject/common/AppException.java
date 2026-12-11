package com.finalproject.common;

/**
 * Base class for all application-level errors that should be reported to the
 * HTTP client as a structured JSON error instead of crashing the request
 * thread or leaking a raw stack trace.
 */
public class AppException extends RuntimeException {

    private final int statusCode;
    private final String errorCode;

    public AppException(int statusCode, String errorCode, String message) {
        super(message);
        this.statusCode = statusCode;
        this.errorCode = errorCode;
    }

    public AppException(int statusCode, String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
        this.errorCode = errorCode;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
