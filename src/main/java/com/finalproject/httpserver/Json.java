package com.finalproject.httpserver;

import java.util.List;
import java.util.Map;

/**
 * Minimal dependency-free JSON writer/reader.
 *
 * The project intentionally avoids a third-party JSON library (Gson/Jackson)
 * so that the whole backend builds and runs with nothing but the JDK. The
 * reader only supports the flat, simple request bodies this API actually
 * receives (single-level objects whose values are strings, numbers,
 * booleans or null); it is not a general purpose JSON parser.
 */
public final class Json {

    private Json() {
    }

    // ----------------------------------------------------------------- write

    public static String write(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(value, sb);
        return sb.toString();
    }

    // Written in plain Java 11 syntax (classic instanceof + cast, classic
    // switch-case) on purpose, so the project compiles on any JDK 11+
    // without relying on newer pattern-matching or switch-expression syntax.
    @SuppressWarnings("unchecked")
    private static void writeValue(Object value, StringBuilder sb) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String) {
            writeString((String) value, sb);
        } else if (value instanceof Number || value instanceof Boolean) {
            sb.append(value);
        } else if (value instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) value;
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                writeString(String.valueOf(entry.getKey()), sb);
                sb.append(':');
                writeValue(entry.getValue(), sb);
            }
            sb.append('}');
        } else if (value instanceof List) {
            List<?> list = (List<?>) value;
            sb.append('[');
            boolean first = true;
            for (Object item : list) {
                if (!first) sb.append(',');
                first = false;
                writeValue(item, sb);
            }
            sb.append(']');
        } else if (value instanceof Object[]) {
            writeValue(List.of((Object[]) value), sb);
        } else {
            // Fallback: stringify anything unexpected rather than throwing,
            // so a single malformed value can't blow up an entire response.
            writeString(value.toString(), sb);
        }
    }

    /**
     * Quotes and escapes a single string the same way {@link #write} would,
     * without wrapping it in an object/array. Used by code (such as the
     * headless-Chrome DevTools driver, see {@code scrape/ChromeSession})
     * that builds small hand-written JSON command strings itself instead
     * of going through {@link #write}.
     */
    public static String quote(String s) {
        StringBuilder sb = new StringBuilder();
        writeString(s, sb);
        return sb.toString();
    }

    private static void writeString(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                    break;
            }
        }
        sb.append('"');
    }

    // ------------------------------------------------------------------ read

    /**
     * Parses a flat JSON object into a Map&lt;String,String&gt;-ish structure
     * where values are returned as Object (String, Double, Boolean or null).
     * Throws IllegalArgumentException on malformed input.
     */
    public static Map<String, Object> parseObject(String text) {
        if (text == null || text.isBlank()) {
            return Map.of();
        }
        Parser p = new Parser(text);
        p.skipWhitespace();
        Object result = p.parseValue();
        if (!(result instanceof Map)) {
            throw new IllegalArgumentException("Expected a JSON object at the top level");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) result;
        return map;
    }

    /**
     * Parses any JSON value - object, array, string, number, boolean or
     * null - at the top level, unlike {@link #parseObject} which requires
     * an object. Used by code that talks to an external JSON protocol
     * where the top-level shape varies (such as the headless-Chrome
     * DevTools driver's {@code /json/list} response, which is a JSON
     * array, and its WebSocket messages, whose "result"/"params" values
     * can themselves be objects, arrays or scalars).
     */
    public static Object parseAny(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Parser p = new Parser(text);
        p.skipWhitespace();
        return p.parseValue();
    }

    private static final class Parser {
        private final String s;
        private int pos;

        Parser(String s) {
            this.s = s;
        }

        void skipWhitespace() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        char peek() {
            if (pos >= s.length()) throw new IllegalArgumentException("Unexpected end of JSON input");
            return s.charAt(pos);
        }

        Object parseValue() {
            skipWhitespace();
            char c = peek();
            if (c == '{') return parseObjectValue();
            if (c == '[') return parseArrayValue();
            if (c == '"') return parseStringValue();
            if (c == 't' || c == 'f') return parseBooleanValue();
            if (c == 'n') {
                expectLiteral("null");
                return null;
            }
            return parseNumberValue();
        }

        Map<String, Object> parseObjectValue() {
            java.util.LinkedHashMap<String, Object> map = new java.util.LinkedHashMap<>();
            pos++; // {
            skipWhitespace();
            if (peek() == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseStringValue();
                skipWhitespace();
                if (peek() != ':') throw new IllegalArgumentException("Expected ':' after key \"" + key + "\"");
                pos++;
                Object value = parseValue();
                map.put(key, value);
                skipWhitespace();
                char c = peek();
                if (c == ',') {
                    pos++;
                } else if (c == '}') {
                    pos++;
                    break;
                } else {
                    throw new IllegalArgumentException("Expected ',' or '}' in JSON object");
                }
            }
            return map;
        }

        List<Object> parseArrayValue() {
            java.util.ArrayList<Object> list = new java.util.ArrayList<>();
            pos++; // [
            skipWhitespace();
            if (peek() == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                char c = peek();
                if (c == ',') {
                    pos++;
                } else if (c == ']') {
                    pos++;
                    break;
                } else {
                    throw new IllegalArgumentException("Expected ',' or ']' in JSON array");
                }
            }
            return list;
        }

        String parseStringValue() {
            if (peek() != '"') throw new IllegalArgumentException("Expected string starting with '\"'");
            pos++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (pos >= s.length()) throw new IllegalArgumentException("Unterminated JSON string");
                char c = s.charAt(pos++);
                if (c == '"') break;
                if (c == '\\') {
                    if (pos >= s.length()) throw new IllegalArgumentException("Unterminated escape sequence");
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case '"':
                            sb.append('"');
                            break;
                        case '\\':
                            sb.append('\\');
                            break;
                        case '/':
                            sb.append('/');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'u':
                            if (pos + 4 > s.length()) throw new IllegalArgumentException("Invalid unicode escape");
                            String hex = s.substring(pos, pos + 4);
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                            break;
                        default:
                            throw new IllegalArgumentException("Invalid escape character: \\" + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }

        Boolean parseBooleanValue() {
            if (s.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (s.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            throw new IllegalArgumentException("Invalid boolean literal");
        }

        void expectLiteral(String literal) {
            if (!s.startsWith(literal, pos)) throw new IllegalArgumentException("Invalid literal, expected " + literal);
            pos += literal.length();
        }

        Double parseNumberValue() {
            int start = pos;
            while (pos < s.length() && "-+0123456789.eE".indexOf(s.charAt(pos)) >= 0) pos++;
            String num = s.substring(start, pos);
            if (num.isEmpty()) throw new IllegalArgumentException("Invalid JSON value at position " + pos);
            try {
                return Double.parseDouble(num);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid number literal: " + num);
            }
        }
    }
}
