package com.finalproject.common;

/** Thrown when a request is missing a required field or the field fails validation. */
public class ValidationException extends AppException {
    public ValidationException(String message) {
        super(400, "VALIDATION_ERROR", message); // 400 is the HTTP status code for bad request
    }
}
