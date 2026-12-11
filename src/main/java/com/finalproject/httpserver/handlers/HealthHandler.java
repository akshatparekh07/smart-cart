// File summary (Akshat Parekh): GET /api/health: quick check that the server is up, with item counts.
package com.finalproject.httpserver.handlers;

import com.finalproject.data.DataStore;
import com.finalproject.data.GroceryCatalog;
import com.finalproject.httpserver.HttpUtil;
import com.sun.net.httpserver.HttpExchange;

import java.util.LinkedHashMap;
import java.util.Map;

public final class HealthHandler {
    private final DataStore dataStore;
    private final GroceryCatalog groceryCatalog;

    public HealthHandler(DataStore dataStore, GroceryCatalog groceryCatalog) {
        this.dataStore = dataStore;
        this.groceryCatalog = groceryCatalog;
    }

    public void handle(HttpExchange exchange) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("documentCount", dataStore.documentCount());
        body.put("vocabularySize", dataStore.getVocabularyTrie().size());
        body.put("groceryOfferCount", groceryCatalog.size());
        body.put("groceryLiveOfferCount", groceryCatalog.liveItemCount());
        body.put("grocerySeedOfferCount", groceryCatalog.seedItemCount());
        HttpUtil.sendJson(exchange, 200, body);
    }
}
