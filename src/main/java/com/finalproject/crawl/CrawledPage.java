package com.finalproject.crawl;

public final class CrawledPage {
    private final String url;
    private final String title;
    private final String text;
    private final int statusCode;

    public CrawledPage(String url, String title, String text, int statusCode) {
        this.url = url;
        this.title = title;
        this.text = text;
        this.statusCode = statusCode;
    }

    public String getUrl() { return url; }
    public String getTitle() { return title; }
    public String getText() { return text; }
    public int getStatusCode() { return statusCode; }
}
