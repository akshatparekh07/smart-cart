// File summary (Akshat Parekh): Thrown when a requested resource (document, route, word, etc.) does not exist.
package com.finalproject.common;

/** Thrown when a requested resource (document, route, word, etc.) does not exist. */
public class NotFoundException extends AppException {
    public NotFoundException(String message) {
        super(404, "NOT_FOUND", message);
    }
}
