package com.finalproject.common;

/** Thrown when a request conflicts with the server's current state (e.g. a scrape is already running). */
public class ConflictException extends AppException {
    public ConflictException(String message) {
        super(409, "CONFLICT", message); // 409 is the HTTP status code for conflict
    }
}
