package com.finalproject.httpserver.handlers;

import com.finalproject.feed.GroceryDealsFeed;
import com.finalproject.httpserver.HttpUtil;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Serves the Trending tab's new "real external signal" section - what's
 * actually trending in Canadian grocery deals right now, from
 * SmartCanucks.ca's public RSS feed (see feed/GroceryDealsFeed.java for why
 * this, and not Google Trends). Shown alongside, never instead of, the
 * existing real-usage search-frequency Trending data from
 * SearchFrequencyHandler - that one stays this project's primary, always-
 * available "real trending" signal; this is additional context.
 */
public final class TrendingFeedHandler {

    private final GroceryDealsFeed feed;

    public TrendingFeedHandler(GroceryDealsFeed feed) {
        this.feed = feed;
    }

    public void handle(HttpExchange exchange) throws Exception {
        GroceryDealsFeed.Snapshot snapshot = feed.latest();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("available", snapshot.available);
        body.put("source", feed.sourceLabel());
        body.put("sourceUrl", "https://www.smartcanucks.ca/");
        body.put("fetchedAt", snapshot.fetchedAt == null ? null : snapshot.fetchedAt.toString());

        List<Map<String, Object>> items = new ArrayList<>();
        for (GroceryDealsFeed.DealItem item : snapshot.items) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("title", item.title);
            entry.put("link", item.link);
            entry.put("pubDate", item.pubDate);
            items.add(entry);
        }
        body.put("items", items);

        HttpUtil.sendJson(exchange, 200, body);
    }
}
