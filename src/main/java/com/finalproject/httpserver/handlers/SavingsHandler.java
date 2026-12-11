// File summary (Akshat Parekh): Serves /api/savings: reruns Compare for 16 common groceries and returns the biggest price spreads and a retailer leaderboard.
package com.finalproject.httpserver.handlers;

import com.finalproject.data.GroceryCatalog;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.scrape.ScrapeScheduler;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The "Savings" dashboard (a feature of our own design, not in the original
 * proposal): concrete, computed proof of what SmartCart's price comparison
 * actually finds, rather than another thing to search one item at a time.
 * All the real work - re-running {@link GroceryCatalog#search} for a fixed
 * list of common grocery items, grouping by directly-comparable unit, and
 * only reporting a spread where one genuinely exists - lives in {@link
 * GroceryCatalog#computeSavings}; this handler just picks the term list,
 * calls it, and serializes the result.
 */
public final class SavingsHandler {

    /**
     * A fixed, deliberately small set of common grocery items to spotlight -
     * not the full catalog (which would just repeat "Browse"), and not
     * driven by search-frequency data (that's the separate, already-
     * mandatory Search Frequency / Trending feature). Picked to span every
     * Browse category so the dashboard isn't produce-only.
     */
    private static final List<String> SPOTLIGHT_QUERIES = List.of(
            "chicken", "milk", "bread", "eggs", "coffee", "cheese", "rice", "pasta",
            "onion", "tomato", "banana", "apple", "butter", "yogurt", "bacon", "flour"
    );

    // Where the real search/ranking logic lives - this handler just calls into it.
    private final GroceryCatalog catalog;
    // Lets us kick off a fresh scrape if the scheduler is currently idle, so the
    // dashboard reflects reasonably fresh data rather than a stale snapshot.
    private final ScrapeScheduler scrapeScheduler;

    public SavingsHandler(GroceryCatalog catalog, ScrapeScheduler scrapeScheduler) {
        this.catalog = catalog;
        this.scrapeScheduler = scrapeScheduler;
    }

    public void handle(HttpExchange exchange) throws Exception {
        // If nothing's currently scraping, nudge one to start so the data behind
        // this dashboard isn't unnecessarily stale.
        if (scrapeScheduler != null) {
            scrapeScheduler.triggerIfIdle();
        }

        // Read the optional "limit" query parameter, defaulting to 8 and capped
        // to the number of terms we actually have to spotlight.
        Map<String, String> params = HttpUtil.queryParams(exchange);
        int limit = HttpUtil.optionalIntParam(params, "limit", 8, 1, SPOTLIGHT_QUERIES.size());

        // Hand off to the real logic: run the fixed term list through the catalog
        // and get back whichever spotlights/leaderboard entries came out of it.
        GroceryCatalog.SavingsResult result = catalog.computeSavings(SPOTLIGHT_QUERIES, limit);

        // Convert each spotlight (one grocery term's cheapest vs. priciest offer)
        // into a plain JSON-friendly map.
        List<Map<String, Object>> spotlights = new ArrayList<>();
        for (GroceryCatalog.SavingsSpotlight s : result.spotlights) {   
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("query", s.query);
            m.put("spreadPercent", s.spreadPercent);
            m.put("cheapest", CompareHandler.toJson(s.cheapest));
            m.put("priciest", CompareHandler.toJson(s.priciest));
            spotlights.add(m);
        }

        // Convert the retailer leaderboard (who was cheapest most often) into
        // plain JSON-friendly maps too.
        List<Map<String, Object>> leaderboard = new ArrayList<>();
        for (GroceryCatalog.RetailerStanding r : result.leaderboard) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("retailer", r.retailer);
            m.put("timesCheapest", r.timesCheapest);
            leaderboard.add(m);
        }

        // Assemble the final response body and send it back as JSON.
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("termsAnalyzed", result.termsAnalyzed);
        body.put("totalOffers", result.totalOffers);
        body.put("totalRetailers", result.totalRetailers);
        body.put("spotlights", spotlights);
        body.put("leaderboard", leaderboard);
        HttpUtil.sendJson(exchange, 200, body);
    }
}
