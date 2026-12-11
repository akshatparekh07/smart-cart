package com.finalproject.common;

/** Thrown when an endpoint is called with an HTTP method it does not support. */
public class MethodNotAllowedException extends AppException {
    public MethodNotAllowedException(String method, String path) {
        super(405, "METHOD_NOT_ALLOWED", "Method " + method + " is not allowed on " + path); // 405 is the HTTP status code for method not allowed
    }
}
