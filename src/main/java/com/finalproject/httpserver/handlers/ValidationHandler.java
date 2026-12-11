// File summary (Akshat Parekh): REST layer for POST /api/validate/email and /api/validate/phone; used by the Share Deals box.
package com.finalproject.httpserver.handlers;

import com.finalproject.common.ValidationException;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.httpserver.Json;
import com.finalproject.regex.EmailValidator;
import com.finalproject.regex.PhoneNumberValidator;
import com.sun.net.httpserver.HttpExchange;

import java.util.LinkedHashMap;
import java.util.Map;

/** Data Validation feature: email and phone number validation with a human-readable failure reason. */
public final class ValidationHandler {

    public void validateEmail(HttpExchange exchange) throws Exception {
        String value = extractValue(exchange, "email");
        String failureReason = EmailValidator.findValidationFailureReason(value);
        respond(exchange, "email", value, failureReason);
    }

    public void validatePhone(HttpExchange exchange) throws Exception {
        String value = extractValue(exchange, "phone");
        String failureReason = PhoneNumberValidator.findValidationFailureReason(value);
        respond(exchange, "phone", value, failureReason);
    }

    private String extractValue(HttpExchange exchange, String fieldName) throws Exception {
        String rawBody = HttpUtil.readBody(exchange);
        Map<String, Object> request = Json.parseObject(rawBody);
        Object value = request.get(fieldName);
        if (!(value instanceof String) || ((String) value).isEmpty()) {
            throw new ValidationException("Request body must include a non-empty '" + fieldName + "' field");
        }
        return (String) value;
    }

    private void respond(HttpExchange exchange, String fieldName, String value, String failureReason) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(fieldName, value);
        body.put("valid", failureReason == null);
        body.put("reason", failureReason);
        HttpUtil.sendJson(exchange, 200, body);
    }
}
