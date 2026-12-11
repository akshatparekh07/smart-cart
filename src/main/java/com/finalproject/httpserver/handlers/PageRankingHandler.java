package com.finalproject.httpserver.handlers;

import com.finalproject.core.PageRanking;
import com.finalproject.data.DataStore;
import com.finalproject.data.GroceryCatalog;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.model.Document;
import com.finalproject.model.GroceryItem;
import com.finalproject.model.RankedPage;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Page Ranking feature: ranks loaded documents for a search term by
 * occurrence count plus, where a real grocery offer currently matches the
 * document's own product-name title, a "price relevance" bonus (cheaper
 * normalized unit price = more relevant) - combining {@link PageRanking}'s
 * pure text-ranking logic with the live {@link GroceryCatalog} the same
 * defensive, nullable way {@link SearchFrequencyHandler} already does.
 */
public final class PageRankingHandler {
    private final DataStore dataStore;
    private final GroceryCatalog catalog;
    private final PageRanking pageRanking = new PageRanking();

    public PageRankingHandler(DataStore dataStore, GroceryCatalog catalog) {
        this.dataStore = dataStore;
        this.catalog = catalog;
    }

    public void handle(HttpExchange exchange) throws Exception {
        Map<String, String> params = HttpUtil.queryParams(exchange);
        String term = HttpUtil.requireParam(params, "term");
        int limit = HttpUtil.optionalIntParam(params, "limit", 10, 1, 50);

        List<RankedPage> ranked = pageRanking.rank(dataStore.getAllDocuments(), term, this::priceRelevance, limit);

        List<Map<String, Object>> results = new ArrayList<>();
        int rank = 0;
        for (RankedPage page : ranked) {
            rank++;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("rank", rank);
            item.put("documentId", page.getDocumentId());
            item.put("title", page.getTitle());
            item.put("source", page.getSource());
            item.put("occurrenceCount", page.getOccurrenceCount());
            item.put("priceRelevance", page.getPriceRelevance());
            item.put("score", page.getScore());
            results.add(item);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("term", term.trim().toLowerCase());
        body.put("rankedPages", results);
        HttpUtil.sendJson(exchange, 200, body);
    }

    /** Cheaper price on a real, currently-matching grocery offer for this document's own title -> higher relevance. */
    private double priceRelevance(Document doc) {
        if (catalog == null || doc.getTitle() == null || doc.getTitle().isBlank()) {
            return 0.0;
        }
        try {
            List<GroceryItem> matches = catalog.search(doc.getTitle(), 1);
            if (matches.isEmpty()) {
                return 0.0;
            }
            var parsed = matches.get(0).getParsedPrice();
            if (parsed == null || parsed.normalizedValue == null || parsed.normalizedValue <= 0) {
                return 0.0;
            }
            return 1.0 / parsed.normalizedValue;
        } catch (Exception e) {
            // Never let a price lookup break ranking itself.
            return 0.0;
        }
    }
}
