package com.finalproject.httpserver.handlers;

import com.finalproject.core.CoSearchTracker;
import com.finalproject.core.EditDistance;
import com.finalproject.core.PriceParser;
import com.finalproject.core.SearchFrequencyTracker;
import com.finalproject.core.SpellChecker;
import com.finalproject.data.DataStore;
import com.finalproject.data.GroceryCatalog;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.model.GroceryItem;
import com.finalproject.scrape.ScrapeScheduler;
import com.sun.net.httpserver.HttpExchange;

import java.util.logging.Level;
import java.util.logging.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CompareHandler { // Handler for comparing grocery items based on a search query, retrieving results from the GroceryCatalog, and providing suggestions for misspelled queries. It also tracks search frequency and co-searches if the respective trackers are provided.

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");

    private final GroceryCatalog catalog; 
    private final DataStore dataStore;
    private final ScrapeScheduler scrapeScheduler;
    private final SearchFrequencyTracker searchFrequencyTracker;
    private final CoSearchTracker coSearchTracker;

    public CompareHandler(GroceryCatalog catalog, DataStore dataStore, ScrapeScheduler scrapeScheduler, // Constructor for CompareHandler without CoSearchTracker, allowing for graceful degradation if the tracker is not available
                           SearchFrequencyTracker searchFrequencyTracker) { // Constructor for CompareHandler without CoSearchTracker, allowing for graceful degradation if the tracker is not available
        this(catalog, dataStore, scrapeScheduler, searchFrequencyTracker, null);
    }

   
    public CompareHandler(GroceryCatalog catalog, DataStore dataStore, ScrapeScheduler scrapeScheduler, // Constructor for CompareHandler with all dependencies, including CoSearchTracker, allowing for full functionality if the tracker is available
                           SearchFrequencyTracker searchFrequencyTracker, CoSearchTracker coSearchTracker) {
        this.catalog = catalog;
        this.dataStore = dataStore;
        this.scrapeScheduler = scrapeScheduler;
        this.searchFrequencyTracker = searchFrequencyTracker;
        this.coSearchTracker = coSearchTracker;
    }

    public void handle(HttpExchange exchange) throws Exception { // Handling an HTTP request for comparing grocery items based on a search query, retrieving results from the GroceryCatalog, and providing suggestions for misspelled queries. It also tracks search frequency and co-searches if the respective trackers are provided.
        if (scrapeScheduler != null) {
            scrapeScheduler.triggerIfIdle();
        }

        Map<String, String> params = HttpUtil.queryParams(exchange); // Extracting query parameters from the HTTP request
        String query = HttpUtil.requireParam(params, "query");
        int limit = HttpUtil.optionalIntParam(params, "limit", 20, 1, 200);
        String city = params.get("city");
        String sessionId = params.get("sessionId");

        if (searchFrequencyTracker != null) { // Recording the search query in the SearchFrequencyTracker for tracking trending searches, if the tracker is available
            try { 
                searchFrequencyTracker.recordSearch(query, null);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Could not record this search for Trending Searches.", e);
            }
        }
        if (coSearchTracker != null) { // Recording the search query in the CoSearchTracker for tracking co-searched terms, if the tracker is available
            try {
                coSearchTracker.record(sessionId, query);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Could not record this search for People Also Search For.", e);
            }
        }

        List<GroceryItem> results = catalog.search(query, limit, city); // Searching for grocery items in the catalog based on the query, limit, and city parameters

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);

        if (results.isEmpty()) { // If no results are found, attempt to provide suggestions for misspelled queries using the SpellChecker
            SpellChecker checker = new SpellChecker(dataStore.getVocabularyTrie(), dataStore.getVocabularyWords());
            String[] tokens = query.toLowerCase().trim().split("\\s+");
            List<String> suggestions = new ArrayList<>();
            StringBuilder correctedBuilder = new StringBuilder();
            boolean anyCorrection = false;

            for (String token : tokens) { // Checking each token in the query for spelling errors and generating suggestions if necessary
                SpellChecker.Result r = checker.check(token);
                if (!r.exists) {
                    suggestions.addAll(r.suggestions);
                    String bestFix = r.suggestions.stream()
                            .filter(s -> isPlausibleTypoFix(token, s))
                            .findFirst()
                            .orElse(null);
                    if (bestFix != null) {
                        correctedBuilder.append(bestFix).append(' ');
                        anyCorrection = true;
                        continue;
                    }
                }
                correctedBuilder.append(token).append(' ');
            }

            if (anyCorrection) { // If any corrections were made to the query, attempt to search again with the corrected query and provide the corrected query in the response
                String correctedQuery = correctedBuilder.toString().trim();
                List<GroceryItem> retried = catalog.search(correctedQuery, limit, city);
                if (!retried.isEmpty()) {
                    results = retried;
                    body.put("correctedFrom", query);
                    body.put("query", correctedQuery);
                }
            }

            if (results.isEmpty()) { // If still no results are found after attempting corrections, provide the suggestions in the response
                body.put("didYouMean", suggestions);
                body.put("offers", List.of());
            }
        }

        body.put("resultCount", results.size());
        if (!results.isEmpty()) {
            List<Map<String, Object>> offers = new ArrayList<>();
            for (GroceryItem item : results) {
                offers.add(toJson(item));
            }
            offers.get(0).put("reason", reasonForBest(results));
            body.put("offers", offers);
        }

        if (coSearchTracker != null) { // If the CoSearchTracker is available, provide related co-searched terms in the response for the given query, allowing users to explore other relevant searches

            body.put("peopleAlsoSearchFor", coSearchTracker.relatedTo((String) body.get("query"), 6));
        }

        HttpUtil.sendJson(exchange, 200, body);
    }

    private static String reasonForBest(List<GroceryItem> ranked) { // Determining the reason for why the best-ranked grocery item is considered the best, based on its price compared to the next closest match. It calculates the percentage savings and provides a descriptive message accordingly.
        GroceryItem best = ranked.get(0);
        PriceParser.ParsedPrice bestPrice = best.getParsedPrice();
        if (bestPrice == null || bestPrice.normalizedValue == null) {
            return "The only offer found with a readable price for this search.";
        }
        GroceryItem runnerUp = null; // Finding the next closest match with a directly comparable unit price for the best-ranked grocery item, if available. It iterates through the ranked list to find a suitable runner-up based on the comparison category and normalized value.
        for (int i = 1; i < ranked.size(); i++) {
            PriceParser.ParsedPrice p = ranked.get(i).getParsedPrice();
            if (p != null && p.normalizedValue != null && p.comparisonCategory.equals(bestPrice.comparisonCategory)) {
                runnerUp = ranked.get(i);
                break;
            }
        }
        if (runnerUp == null) { // If no suitable runner-up is found, it indicates that the best-ranked grocery item is the only offer with a directly comparable unit price for the search query.
            return "The only offer found with a directly comparable unit price for this search.";
        }
        PriceParser.ParsedPrice runnerPrice = runnerUp.getParsedPrice();
        if (runnerPrice.normalizedValue <= 0) {
            return "Lowest unit price found for this search.";
        }
        double savingsPercent = (1 - (bestPrice.normalizedValue / runnerPrice.normalizedValue)) * 100;
        if (savingsPercent < 0.5) {
            return "Tied for the lowest unit price found (within a rounding error of " + runnerUp.getRetailer() + ").";
        }
        if (savingsPercent >= 90) {
          
            return "Noticeably cheaper per unit than the next closest match (" + runnerUp.getRetailer() + " at " + runnerUp.getPriceText() + ")."; // If the savings percentage is 90% or more, it indicates that the best-ranked grocery item is significantly cheaper per unit than the next closest match, and it provides a descriptive message accordingly.
        }
        return String.format(java.util.Locale.US,
                "%.0f%% cheaper per unit than the next closest match (%s at %s).",
                savingsPercent, runnerUp.getRetailer(), runnerUp.getPriceText()); // Returning a formatted message indicating the percentage savings and the details of the next closest match for the best-ranked grocery item.
    }


    private static boolean isPlausibleTypoFix(String original, String suggestion) { // Checking if the suggestion is a plausible typo fix for the original token, based on the first character and edit distance. It returns true if the suggestion starts with the same character as the original and has an edit distance of 1 or less, indicating a likely typo correction.
        if (suggestion == null || suggestion.isBlank()) return false;
        if (original.charAt(0) != suggestion.charAt(0)) return false;
        return EditDistance.distance(original, suggestion) <= 1;
    }

    static Map<String, Object> toJson(GroceryItem item) { // Converting a GroceryItem object to a JSON-like map representation, including all its fields and parsed price information if available. It creates a LinkedHashMap to maintain the order of the fields in the resulting JSON representation.
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("recordId", item.getRecordId());
        m.put("productName", item.getProductName());
        m.put("retailer", item.getRetailer());
        m.put("category", item.getCategory());
        m.put("priceText", item.getPriceText());
        m.put("location", item.getLocation());
        m.put("sourceUrl", item.getPageUrl());
        m.put("imageUrl", item.getImageUrl());

        PriceParser.ParsedPrice p = item.getParsedPrice(); // Retrieving the parsed price information from the GroceryItem object, if available, and adding it to the JSON-like map representation. It includes the raw amount, unit, comparable category, and normalized value of the price for further analysis or display purposes.
        if (p != null) {
            m.put("rawAmount", p.rawAmount);
            m.put("unit", p.rawUnit);
            m.put("comparableCategory", p.comparisonCategory);
            m.put("normalizedValue", p.normalizedValue);
        }
        return m;
    }
}
