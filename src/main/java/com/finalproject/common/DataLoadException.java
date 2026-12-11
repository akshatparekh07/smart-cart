package com.finalproject.common;

/** Thrown when the bundled/startup dataset cannot be read or parsed. */
public class DataLoadException extends AppException {
    public DataLoadException(String message) {
        super(500, "DATA_LOAD_ERROR", message); // 500 is the HTTP status code for internal server error
    }

    public DataLoadException(String message, Throwable cause) {
        super(500, "DATA_LOAD_ERROR", message, cause);
    }
}
