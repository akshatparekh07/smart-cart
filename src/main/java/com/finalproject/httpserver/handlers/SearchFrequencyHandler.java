// File summary (Akshat Parekh): REST layer: POST /api/searchfrequency records a search; GET /api/searchfrequency/top returns the most-searched words with live Compare context.
package com.finalproject.httpserver.handlers;

import com.finalproject.core.PriceParser;
import com.finalproject.core.SearchFrequencyTracker;
import com.finalproject.data.GroceryCatalog;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.httpserver.Json;
import com.finalproject.model.GroceryItem;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Search Frequency / "Trending Searches" feature: POST records a search for
 * a word (optionally checking/locating it in a supplied reference text via
 * KMP) and returns the running total; GET /top returns the most-searched
 * words, each enriched with live Compare Groceries context (how many
 * matching offers exist right now, and the cheapest one) so Trending reads
 * as real grocery intelligence rather than a bare word/count table.
 * {@link CompareHandler} also calls {@code tracker.recordSearch(...)} on
 * every real Compare Groceries search, so this reflects actual usage, not
 * only whatever was typed into the Trending tab's own "Record Search" box.
 */
public final class SearchFrequencyHandler {
    private final SearchFrequencyTracker tracker;
    private final GroceryCatalog catalog;

    public SearchFrequencyHandler(SearchFrequencyTracker tracker, GroceryCatalog catalog) {
        this.tracker = tracker;
        this.catalog = catalog;
    }

    public void record(HttpExchange exchange) throws Exception {
        String rawBody = HttpUtil.readBody(exchange);
        Map<String, Object> request = Json.parseObject(rawBody);

        Object wordObj = request.get("word");
        if (!(wordObj instanceof String) || ((String) wordObj).isBlank()) {
            throw new com.finalproject.common.ValidationException("Request body must include a non-blank 'word' field");
        }
        Object referenceTextObj = request.get("referenceText");
        String referenceText = referenceTextObj instanceof String ? (String) referenceTextObj : null;

        SearchFrequencyTracker.SearchResult result = tracker.recordSearch((String) wordObj, referenceText);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("word", result.word);
        body.put("totalSearches", result.totalSearches);
        body.put("occurrenceIndexesInReferenceText", result.occurrenceIndexesInReferenceText);
        HttpUtil.sendJson(exchange, 200, body);
    }

    public void top(HttpExchange exchange) throws Exception {
        Map<String, String> params = HttpUtil.queryParams(exchange);
        int limit = HttpUtil.optionalIntParam(params, "limit", 20, 1, 500);

        Map<String, Integer> all = tracker.getAllSearchFrequencies();
        int totalSearches = all.values().stream().mapToInt(Integer::intValue).sum();
        int highestCount = all.values().stream().mapToInt(Integer::intValue).max().orElse(0);

        List<Map<String, Object>> topSearches = new ArrayList<>();
        int rank = 0;
        for (var entry : all.entrySet()) {
            if (rank >= limit) break;
            rank++;
            String word = entry.getKey();
            int searchCount = entry.getValue();

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("rank", rank);
            item.put("word", word);
            item.put("searchCount", searchCount);
            // 1.0 for the current top term, scaling down from there - lets the GUI
            // draw a relative "how hot is this" bar/flame tier without it having to
            // know the max itself.
            item.put("relativeVolume", highestCount == 0 ? 0.0 : (double) searchCount / highestCount);
            attachGroceryContext(item, word);
            topSearches.add(item);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("topSearches", topSearches);
        body.put("totalSearchesRecorded", totalSearches);
        body.put("uniqueTermsTracked", all.size());
        HttpUtil.sendJson(exchange, 200, body);
    }

    /**
     * Enriches one trending entry with how many Compare Groceries offers
     * currently match it, and the single cheapest one, so "milk is
     * trending" comes with "here's the actual best deal on milk right
     * now" rather than just a bare count. catalog is nullable (mirrors
     * CompareHandler's own defensive nullability) so this feature degrades
     * gracefully rather than breaking Trending entirely if grocery data
     * isn't available for some reason.
     */
    private void attachGroceryContext(Map<String, Object> item, String word) {
        if (catalog == null) {
            return;
        }
        try {
            List<GroceryItem> matches = catalog.search(word, 50);
            item.put("matchingOfferCount", matches.size());
            if (!matches.isEmpty()) {
                GroceryItem cheapest = matches.get(0); // search() already ranks cheapest-first
                Map<String, Object> offer = new LinkedHashMap<>();
                offer.put("productName", cheapest.getProductName());
                offer.put("retailer", cheapest.getRetailer());
                offer.put("priceText", cheapest.getPriceText());
                PriceParser.ParsedPrice p = cheapest.getParsedPrice();
                if (p != null) {
                    offer.put("comparableCategory", p.comparisonCategory);
                    offer.put("normalizedValue", p.normalizedValue);
                }
                item.put("cheapestOffer", offer);
            }
        } catch (Exception e) {
            // Never let an enrichment lookup break the Trending list itself.
            item.put("matchingOfferCount", 0);
        }
    }
}
