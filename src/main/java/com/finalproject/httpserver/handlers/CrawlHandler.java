package com.finalproject.httpserver.handlers;

import com.finalproject.crawl.CrawledPage;
import com.finalproject.crawl.WebCrawler;
import com.finalproject.data.DataStore;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.httpserver.Json;
import com.finalproject.model.Document;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Live crawl endpoint: fetches real pages from the web starting at the given
 * seed URL (Web Crawler + HTML Parser features), then feeds every
 * successfully parsed page into the shared {@link DataStore} so it
 * immediately becomes searchable/rankable/indexable through the other
 * endpoints.
 */
public final class CrawlHandler {
    private final DataStore dataStore;
    private final WebCrawler webCrawler = new WebCrawler();
    private final AtomicInteger crawlDocumentSequence = new AtomicInteger(1);

    public CrawlHandler(DataStore dataStore) {
        this.dataStore = dataStore;
    }

    public void handle(HttpExchange exchange) throws Exception {
        String body = HttpUtil.readBody(exchange);
        Map<String, Object> request = Json.parseObject(body);

        Object urlObj = request.get("url");
        if (!(urlObj instanceof String) || ((String) urlObj).isBlank()) {
            throw new com.finalproject.common.ValidationException("Request body must include a non-blank 'url' field");
        }
        String url = ((String) urlObj).trim();

        int maxPages = extractInt(request, "maxPages", 5, 1, 50);
        boolean sameDomainOnly = extractBool(request, "sameDomainOnly", true);

        WebCrawler.CrawlResult result = webCrawler.crawl(url, maxPages, sameDomainOnly);

        List<Map<String, Object>> crawledSummaries = new ArrayList<>();
        for (CrawledPage page : result.pages) {
            String docId = "crawl-" + crawlDocumentSequence.getAndIncrement();
            dataStore.addDocument(new Document(docId, page.getUrl(), page.getTitle(), page.getText()));

            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("documentId", docId);
            summary.put("url", page.getUrl());
            summary.put("title", page.getTitle());
            summary.put("statusCode", page.getStatusCode());
            summary.put("wordCount", page.getText().isBlank() ? 0 : page.getText().trim().split("\\s+").length);
            crawledSummaries.add(summary);
        }

        Map<String, Object> responseBody = new LinkedHashMap<>();
        responseBody.put("seedUrl", url);
        responseBody.put("pagesCrawled", crawledSummaries.size());
        responseBody.put("pagesSkipped", result.skipped.size());
        responseBody.put("pages", crawledSummaries);
        responseBody.put("skipped", result.skipped);
        HttpUtil.sendJson(exchange, 200, responseBody);
    }

    private int extractInt(Map<String, Object> request, String key, int defaultValue, int min, int max) {
        Object value = request.get(key);
        if (value == null) return defaultValue;
        if (!(value instanceof Number)) {
            throw new com.finalproject.common.ValidationException("Field '" + key + "' must be a number");
        }
        int intValue = ((Number) value).intValue();
        if (intValue < min || intValue > max) {
            throw new com.finalproject.common.ValidationException("Field '" + key + "' must be between " + min + " and " + max);
        }
        return intValue;
    }

    private boolean extractBool(Map<String, Object> request, String key, boolean defaultValue) {
        Object value = request.get(key);
        if (value == null) return defaultValue;
        if (!(value instanceof Boolean)) {
            throw new com.finalproject.common.ValidationException("Field '" + key + "' must be a boolean");
        }
        return (Boolean) value;
    }
}
