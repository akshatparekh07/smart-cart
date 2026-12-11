package com.finalproject.httpserver;

import com.finalproject.common.AppException;
import com.finalproject.common.MethodNotAllowedException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Wraps every API endpoint with uniform, defensive error handling so that:
 *  - a bad request (missing/invalid parameter) always comes back as a clean
 *    400 JSON error instead of a stack trace or a hung connection,
 *  - an unexpected server-side failure is logged in full (with a correlation
 *    id) but the client only ever sees a safe, generic message,
 *  - unsupported HTTP methods return 405 instead of being silently ignored.
 *
 * Every handler in this project is registered through {@link #of} so this
 * behaviour cannot be accidentally skipped for a new endpoint.
 */
public final class ApiHandler implements HttpHandler {

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");

    @FunctionalInterface
    public interface Action {
        void run(HttpExchange exchange) throws Exception;
    }

    private final Set<String> allowedMethods;
    private final Action action;
    // Private constructor to enforce the use of the factory method. This ensures that all API endpoints have consistent error handling and method checking.
    private ApiHandler(Set<String> allowedMethods, Action action) {
        this.allowedMethods = allowedMethods;
        this.action = action;
    }

    // Factory method to create an ApiHandler with the specified allowed HTTP methods and action to perform. This ensures that all API endpoints have consistent error handling and method checking.
    public static HttpHandler of(Set<String> allowedMethods, Action action) {
        return new ApiHandler(allowedMethods, action);
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        try {
            if ("OPTIONS".equalsIgnoreCase(method)) {
                HttpUtil.applyCommonHeaders(exchange); // Apply common headers for CORS preflight requests
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!allowedMethods.contains(method.toUpperCase())) {
                throw new MethodNotAllowedException(method, exchange.getRequestURI().getPath());
            }
            action.run(exchange);
        } catch (AppException e) {
            LOGGER.log(Level.FINE, "Handled application error: " + e.getMessage());
            sendError(exchange, e.getStatusCode(), e.getErrorCode(), e.getMessage());
        } catch (IllegalArgumentException e) {
            // Thrown by parameter parsing / our hand-rolled JSON parser on malformed input.
            sendError(exchange, 400, "BAD_REQUEST", e.getMessage());
        } catch (Exception e) {
            String correlationId = UUID.randomUUID().toString();
            LOGGER.log(Level.SEVERE, "Unhandled error [" + correlationId + "] on "
                    + exchange.getRequestURI(), e);
            sendError(exchange, 500, "INTERNAL_ERROR",
                    "Something went wrong while processing this request. Reference: " + correlationId);
        }
    }

    private void sendError(HttpExchange exchange, int status, String code, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", true);
        body.put("code", code);
        body.put("message", message);
        body.put("status", status);
        try {
            HttpUtil.sendJson(exchange, status, body);
        } catch (IOException ioException) {
            LOGGER.log(Level.WARNING, "Failed to write error response", ioException);
        }
    }
}
