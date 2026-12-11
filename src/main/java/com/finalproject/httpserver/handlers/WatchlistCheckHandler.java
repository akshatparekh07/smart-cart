// Acc project/project/src/main/java/com/finalproject/httpserver/handlers/WatchlistCheckHandler.java

package com.finalproject.httpserver.handlers; 

import com.finalproject.common.ValidationException;
import com.finalproject.data.GroceryCatalog; 
import com.finalproject.httpserver.HttpUtil; 
import com.finalproject.httpserver.Json; 
import com.finalproject.model.GroceryItem; 
import com.sun.net.httpserver.HttpExchange; 

import java.util.ArrayList; 
import java.util.LinkedHashMap; 
import java.util.List; 
import java.util.Map; 

// Handler for checking a list of record IDs against the grocery catalog.
public final class WatchlistCheckHandler { 

    private static final int MAX_IDS_PER_REQUEST = 100; // Limiting the number of record IDs that can be checked in a single request to prevent abuse.

    private final GroceryCatalog catalog; // Storing a reference to the grocery catalog for lookups.

    // Constructing a new WatchlistCheckHandler with the provided grocery catalog for lookups.
    public WatchlistCheckHandler(GroceryCatalog catalog) {
        this.catalog = catalog; 
    }

    public void handle(HttpExchange exchange) throws Exception {
        String body = HttpUtil.readBody(exchange); 
        Map<String, Object> request = Json.parseObject(body); 

        Object idsRaw = request.get("recordIds"); 
        if (!(idsRaw instanceof List)) {
            throw new ValidationException("Request body must include a 'recordIds' array."); // Throwing a validation exception if the "recordIds" field is missing or not an array, indicating that the request is malformed.
        }

        List<String> recordIds = new ArrayList<>();
        for (Object o : (List<?>) idsRaw) {
            if (o instanceof String && !((String) o).isBlank()) {
                recordIds.add((String) o); 
            }
            if (recordIds.size() >= MAX_IDS_PER_REQUEST) break;
        }

        Map<String, GroceryItem> found = catalog.findByRecordIds(recordIds); // Looking up the provided record IDs in the grocery catalog, returning a map of found items keyed by their record IDs.

        Map<String, Object> offersJson = new LinkedHashMap<>(); // Preparing the response JSON object to include the found grocery items, preserving the order of record IDs as they were provided in the request.
        for (String id : recordIds) {
            GroceryItem item = found.get(id); 
            offersJson.put(id, item == null ? null : CompareHandler.toJson(item)); 
        }

        Map<String, Object> responseBody = new LinkedHashMap<>();
        responseBody.put("offers", offersJson); 
        HttpUtil.sendJson(exchange, 200, responseBody); 
    }
}
