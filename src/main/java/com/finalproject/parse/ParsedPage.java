package com.finalproject.parse;

import java.util.List;

/** Result of running the HTML parser over one fetched page. */
public final class ParsedPage {
    private final String title;
    private final String text;
    private final List<String> links;

    public ParsedPage(String title, String text, List<String> links) {
        this.title = title;
        this.text = text;
        this.links = links;
    }

    public String getTitle() { return title; }
    public String getText() { return text; }
    public List<String> getLinks() { return links; }
}
