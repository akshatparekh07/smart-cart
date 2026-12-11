package com.finalproject.httpserver.handlers;

import com.finalproject.core.InvertedIndex;
import com.finalproject.data.DataStore;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.model.Document;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Inverted Indexing feature: given a term, returns every document that
 * contains it, built as a HashMap term -> document ids (plus an
 * {com.finalproject.core.trie.InvertedIndexTrie} alongside it) per
 * the assignment's design. The index is rebuilt fresh from whatever
 * {DataStore} currently holds on every request - the bundled dataset
 * is small enough (well under a thousand rows) that this costs single-digit
 * milliseconds and sidesteps any cache-invalidation bugs from newly-crawled
 * documents arriving between requests.
 */
public final class InvertedIndexHandler {
    private final DataStore dataStore;

    public InvertedIndexHandler(DataStore dataStore) {
        this.dataStore = dataStore;
    }

    public void handle(HttpExchange exchange) throws Exception {
        Map<String, String> params = HttpUtil.queryParams(exchange);
        String term = HttpUtil.requireParam(params, "term");
        int limit = HttpUtil.optionalIntParam(params, "limit", 20, 1, 200);

        InvertedIndex index = new InvertedIndex();
        index.indexAll(dataStore.getAllDocuments());
        Set<String> documentIds;
        try{
        documentIds = index.lookup(term);
        }
        catch (com.finalproject.common.ValidationException e){
            HttpUtil.sendJson(exchange, 400, Map.of("error", e.getMessage()));
            return;
        }

        List<Map<String, Object>> matches = new ArrayList<>();
        int count = 0;
        for (String id : documentIds) {
            if (count >= limit) {
                break;
            }
            count++;
            Document doc = dataStore.getDocument(id);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("documentId", id);
            if (doc != null) {
                entry.put("title", doc.getTitle());
                entry.put("source", doc.getSource());
            }
            matches.add(entry);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("term", term.trim().toLowerCase());
        body.put("documentCount", documentIds.size());
        body.put("documents", matches);
        body.put("indexedTermCount", index.indexedTermCount());
        HttpUtil.sendJson(exchange, 200, body);
    }
}
