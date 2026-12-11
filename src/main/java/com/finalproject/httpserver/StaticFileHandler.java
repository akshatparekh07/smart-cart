package com.finalproject.httpserver;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Serves the bundled single-page website (static HTML/CSS/JS) that acts as a
 * GUI on top of the REST API. Resolves every request underneath a single
 * root directory and refuses to serve anything that would resolve outside of
 * it (classic path-traversal guard), falling back to index.html for
 * unknown paths so the page can do simple client-side routing.
 *
 * <p>This handler is registered at the server's catch-all "/" context, so
 * {@link com.sun.net.httpserver.HttpServer}'s longest-prefix-match routing
 * sends ANY request that doesn't hit a more specific registered context here
 * - including a request under "/api/" for a route that, for whatever reason
 * (a feature that failed to start, a typo, a client calling a removed
 * endpoint), was never registered. Silently answering such a request with
 * the SPA's index.html (200, text/html) would be actively misleading: the
 * frontend expects JSON from anything under "/api/", and feeding it an HTML
 * page makes {@code JSON.parse} fail with a confusing, generic error instead
 * of a clear "this endpoint doesn't exist" message. So "/api/" paths are
 * special-cased here: they always get a real, structured JSON error (same
 * shape as {@link ApiHandler}'s own error responses) and never the SPA
 * fallback, even though this handler has no idea which specific API routes
 * are supposed to exist.
 */
public final class StaticFileHandler implements HttpHandler {

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");

    private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
            Map.entry("html", "text/html; charset=utf-8"),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("js", "application/javascript; charset=utf-8"),
            Map.entry("json", "application/json; charset=utf-8"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("png", "image/png"),
            Map.entry("ico", "image/x-icon")
    );

    private final Path root;

    public StaticFileHandler(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            final String originalPath = URI.create(exchange.getRequestURI().getPath()).getPath();
            boolean isApiPath = originalPath.startsWith("/api/") || originalPath.equals("/api");

            String requestPath = originalPath;
            if (requestPath.equals("/") || requestPath.isBlank()) {
                requestPath = "/index.html";
            }

            // Resolve the requested path against the root directory, normalizing to prevent path traversal attacks. If the resolved path is outside the root, return a 403 Forbidden error. If the file doesn't exist or is a directory, return a 404 Not Found error for API paths or serve index.html for non-API paths. Finally, read the file's bytes and send them in the response with the appropriate content type.
            Path resolved = root.resolve("." + requestPath).normalize();
            if (!resolved.startsWith(root)) {
                // Attempted path traversal (e.g. "/../../etc/passwd"); refuse rather
                // than guess, and don't leak the resolved path back to the client.
                if (isApiPath) {
                    sendApiError(exchange, 403, "FORBIDDEN", "This path is not allowed.");
                } else {
                    sendPlainText(exchange, 403, "Forbidden");
                }
                return;
            }
            // If the resolved path doesn't exist or is a directory, handle it based on whether it's an API path or not. For API paths, return a structured JSON error indicating that the route is not available. For non-API paths, fall back to serving index.html if it exists; otherwise, return a 404 Not Found error.
            if (!Files.exists(resolved) || Files.isDirectory(resolved)) {
                if (isApiPath) {
                    // This handler only runs when no more-specific "/api/..." context
                    // matched the request, i.e. this API route genuinely does not
                    // exist right now (never started, mistyped, or removed). Say so
                    // in the same structured JSON shape every other API error uses,
                    // instead of silently handing back the SPA's index.html - that
                    // would be a 200 that looks like success but breaks JSON.parse
                    // on the frontend, turning a clear "missing route" into a
                    // confusing "couldn't understand the response" failure.
                    LOGGER.warning(() -> "Unmatched API route requested: " + originalPath
                            + " (feature not started, or client called a route that doesn't exist)");
                    sendApiError(exchange, 404, "NOT_FOUND",
                            "This API route is not available right now: " + originalPath
                                    + ". If this looks like a feature your server should have, check "
                                    + "the server's startup log for a warning about it failing to start.");
                    return;
                }
                resolved = root.resolve("index.html");
                if (!Files.exists(resolved)) {
                    sendPlainText(exchange, 404, "Not found");
                    return;
                }
            }

            String extension = extensionOf(resolved.getFileName().toString());
            String contentType = CONTENT_TYPES.getOrDefault(extension, "application/octet-stream");
            byte[] bytes = Files.readAllBytes(resolved);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to serve static file", e);
            String path = safePath(exchange);
            try {
                if (path.startsWith("/api/") || path.equals("/api")) {
                    sendApiError(exchange, 500, "INTERNAL_ERROR", "Internal server error while handling this API route.");
                } else {
                    sendPlainText(exchange, 500, "Internal server error while serving static content");
                }
            } catch (IOException ioException) {
                LOGGER.log(Level.WARNING, "Failed to write error response", ioException);
            }
        }
    }

    private static String safePath(HttpExchange exchange) {
        try {
            return exchange.getRequestURI().getPath();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot >= 0 ? filename.substring(dot + 1).toLowerCase() : "";
    }

    private static void sendPlainText(HttpExchange exchange, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    /**
     * Sends a JSON error body matching {@link ApiHandler}'s own error contract
     * ({@code {"error":true,"code":...,"message":...,"status":...}}) so the
     * frontend's existing error-handling path (which reads {@code body.message}
     * off any non-2xx JSON response) works for this unmatched-route case
     * exactly the same way it does for every other API error, with no special
     * casing needed on the client.
     */
    private static void sendApiError(HttpExchange exchange, int status, String code, String message) throws IOException {
        String json = "{\"error\":true,\"code\":\"" + escape(code) + "\",\"message\":\""
                + escape(message) + "\",\"status\":" + status + "}";
        byte[] bytes = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    // Escape special characters in a string for safe inclusion in JSON. This method handles characters that need to be escaped in JSON strings, such as quotes, backslashes, and control characters. It ensures that the resulting string can be safely embedded in a JSON response without breaking the JSON syntax or causing parsing errors on the client side.
    private static String escape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }
}
