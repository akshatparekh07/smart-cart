// File summary (Akshat Parekh): A unit of searchable content: a crawled page or a loaded dataset row.
package com.finalproject.model;

import java.util.Objects;

/** A unit of indexed/searchable content: a crawled page, or a loaded dataset row. */
public final class Document {
    private final String id;
    private final String source;   // URL, file name, or CSV row reference
    private final String title;
    private final String text;

    public Document(String id, String source, String title, String text) {
        this.id = Objects.requireNonNull(id, "id");
        this.source = source == null ? "" : source;
        this.title = title == null ? "" : title;
        this.text = text == null ? "" : text;
    }

    public String getId() { return id; }
    public String getSource() { return source; }
    public String getTitle() { return title; }
    public String getText() { return text; }

    public int wordCount() {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return 0;
        return trimmed.split("\\s+").length;
    }
}
