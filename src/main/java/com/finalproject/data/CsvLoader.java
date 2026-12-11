package com.finalproject.data;

import com.finalproject.common.DataLoadException;
import com.finalproject.model.Document;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads the bundled master dataset CSV (quoted-field aware, so values with
 * embedded commas/newlines such as the JSON column are parsed correctly)
 * into {@link Document}s that seed the vocabulary/index/ranking features at
 * startup, without requiring a live crawl first.
 *
 * Loading is strictly best-effort: if the file is missing or malformed, the
 * server still starts (with an empty/''live crawl only'' dataset) rather
 * than crashing on boot - a missing demo dataset should never take down the
 * whole backend.
 */
public final class CsvLoader {

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");

    private CsvLoader() {
    }

    public static List<Document> loadQuietly(Path csvPath) {
        try {
            return load(csvPath);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not load bundled dataset from " + csvPath
                    + " - starting with an empty dataset instead.", e);
            return List.of();
        }
    }

    public static List<Document> load(Path csvPath) {
        List<List<String>> rows = readRows(csvPath);
        if (rows.isEmpty()) {
            return List.of();
        }

        List<String> header = rows.get(0);
        int idColumn = indexOfHeader(header, "record_id");
        int urlColumn = indexOfHeader(header, "page_url");
        int textColumn = indexOfHeader(header, "page_text");
        int nameColumn = indexOfHeader(header, "product_name");

        List<Document> documents = new ArrayList<>();
        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String id = valueAt(row, idColumn, "row-" + r);
            String source = valueAt(row, urlColumn, "");
            String title = valueAt(row, nameColumn, "");
            String explicitText = valueAt(row, textColumn, "");
            String text = explicitText.isBlank() ? String.join(" ", row) : explicitText;
            documents.add(new Document(id, source, title, text));
        }
        return documents;
    }

    private static String valueAt(List<String> row, int column, String fallback) {
        if (column < 0 || column >= row.size()) return fallback;
        String v = row.get(column);
        return v == null ? fallback : v;
    }

    /** Package-visible so other loaders reading the same CSV (e.g. {@link GroceryCatalog}) don't duplicate this. */
    static int indexOfHeader(List<String> header, String name) {
        for (int i = 0; i < header.size(); i++) {
            // Tolerate a leading UTF-8 BOM on the very first header cell.
            String cleaned = header.get(i).replace("﻿", "").trim();
            if (cleaned.equalsIgnoreCase(name)) return i;
        }
        return -1;
    }

    static String cellAt(List<String> row, int column) {
        if (column < 0 || column >= row.size()) return "";
        String v = row.get(column);
        return v == null ? "" : v;
    }

    /** Reads and parses the CSV into raw rows (including the header row at index 0). Package-visible for reuse. */
    static List<List<String>> readRows(Path csvPath) {
        if (!Files.exists(csvPath)) {
            throw new DataLoadException("Dataset file not found: " + csvPath);
        }
        String csvText;
        try {
            csvText = Files.readString(csvPath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DataLoadException("Could not read dataset file: " + csvPath, e);
        }
        return parseCsv(csvText);
    }

    /** RFC-4180-ish CSV parser: handles quoted fields, escaped quotes, and commas/newlines inside quotes. */
    private static List<List<String>> parseCsv(String csvText) {
        List<List<String>> rows = new ArrayList<>();
        List<String> currentRow = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;

        int i = 0;
        int n = csvText.length();
        while (i < n) {
            char c = csvText.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && csvText.charAt(i + 1) == '"') {
                        field.append('"');
                        i += 2;
                        continue;
                    }
                    inQuotes = false;
                    i++;
                    continue;
                }
                field.append(c);
                i++;
            } else {
                if (c == '"') {
                    inQuotes = true;
                    i++;
                } else if (c == ',') {
                    currentRow.add(field.toString());
                    field.setLength(0);
                    i++;
                } else if (c == '\r') {
                    i++;
                } else if (c == '\n') {
                    currentRow.add(field.toString());
                    field.setLength(0);
                    rows.add(currentRow);
                    currentRow = new ArrayList<>();
                    i++;
                } else {
                    field.append(c);
                    i++;
                }
            }
        }
        if (field.length() > 0 || !currentRow.isEmpty()) {
            currentRow.add(field.toString());
            rows.add(currentRow);
        }
        return rows;
    }
}
