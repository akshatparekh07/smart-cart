package com.finalproject.httpserver.handlers;

import com.finalproject.data.GroceryCatalog;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.model.GroceryItem;
import com.finalproject.scrape.ScrapeScheduler;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
public final class BrowseHandler { 

    private final GroceryCatalog catalog;
    private final ScrapeScheduler scrapeScheduler;

    public BrowseHandler(GroceryCatalog catalog, ScrapeScheduler scrapeScheduler) { // Where the real search/ranking logic lives - this handler just calls into it.
        this.catalog = catalog;
        this.scrapeScheduler = scrapeScheduler;
    }

    public void handle(HttpExchange exchange) throws Exception {
        if (scrapeScheduler != null) {
            scrapeScheduler.triggerIfIdle(); // If nothing's currently scraping, nudge one to start so the data behind this dashboard isn't unnecessarily stale.
        }

        Map<String, String> params = HttpUtil.queryParams(exchange);
        int perCategoryLimit = HttpUtil.optionalIntParam(params, "perCategory", 8, 1, 50); // Read the optional "perCategory" query parameter, defaulting to 8 and capped to 50.
        int bestDealsLimit = HttpUtil.optionalIntParam(params, "bestDeals", 12, 1, 50); // Read the optional "bestDeals" query parameter, defaulting to 12 and capped to 50.
        String city = params.get("city");

        GroceryCatalog.BrowseResult result = catalog.browse(perCategoryLimit, bestDealsLimit, city); // Hand off to the real logic: run the fixed term list through the catalog and get back whichever spotlights/leaderboard entries came out of it.

        List<Map<String, Object>> categories = new ArrayList<>();
        for (GroceryCatalog.CategorySection section : result.categories) { // Convert each category section (one grocery term's cheapest vs. priciest offer) into a plain JSON-friendly map.
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("name", section.name);
            List<Map<String, Object>> items = toJsonList(section.items);
         
            if (!items.isEmpty()) {
                items.get(0).put("reason", "Cheapest " + section.name.toLowerCase() + " offer currently tracked.");
            }
            c.put("items", items);
            categories.add(c);
        }

        List<Map<String, Object>> bestDeals = new ArrayList<>();
        for (GroceryCatalog.DealEntry deal : result.bestDeals) { // Convert each deal entry into a plain JSON-friendly map.
            Map<String, Object> d = new LinkedHashMap<>(CompareHandler.toJson(deal.item));
            d.put("dealCategory", deal.category);
            d.put("valueRatio", deal.valueRatio);
            d.put("reason", reasonForDeal(deal));
            bestDeals.add(d);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("categories", categories);
        body.put("bestDeals", bestDeals);
        HttpUtil.sendJson(exchange, 200, body);
    }

    private static String reasonForDeal(GroceryCatalog.DealEntry deal) { // Generate a human-readable reason for why this deal is considered a good one.
        if (deal.valueRatio == null || deal.valueRatio >= 1) {
            return "One of the better-priced " + deal.category.toLowerCase() + " offers currently tracked.";
        }
        double belowAverage = (1 - deal.valueRatio) * 100;

        if (belowAverage >= 90) {
            return "Noticeably cheaper than the average price for " + deal.category.toLowerCase() + " right now.";
        }
        return String.format(java.util.Locale.US,
                "%.0f%% below the average price for %s right now.", belowAverage, deal.category.toLowerCase());
    }

    private List<Map<String, Object>> toJsonList(List<GroceryItem> items) { // Convert a list of GroceryItem objects into a list of JSON-friendly maps.
        List<Map<String, Object>> out = new ArrayList<>();
        for (GroceryItem item : items) {
            out.add(CompareHandler.toJson(item));
        }
        return out;
    }
}
