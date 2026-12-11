package com.finalproject.httpserver.handlers;

import com.finalproject.basket.BasketPlanner;
import com.finalproject.common.ValidationException;
import com.finalproject.data.GroceryCatalog;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.httpserver.Json;
import com.finalproject.httpserver.handlers.CompareHandler;
import com.finalproject.model.GroceryItem;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Weekly Basket Planner endpoint (new feature - see basket/BasketPlanner.java
 * for the actual engine and its "real prices, honest coverage" rules).
 *
 * POST /api/basket  body: {"items": ["milk","bread","eggs"], "city": "Toronto"}
 */
public final class BasketHandler {

    private static final int MAX_ITEMS_PER_BASKET = 25;

    private final BasketPlanner planner;

    public BasketHandler(GroceryCatalog catalog) {
        this.planner = new BasketPlanner(catalog);
    }

    public void handle(HttpExchange exchange) throws Exception {
        String body = HttpUtil.readBody(exchange);
        Map<String, Object> request = Json.parseObject(body);

        Object itemsRaw = request.get("items");
        if (!(itemsRaw instanceof List) || ((List<?>) itemsRaw).isEmpty()) {
            throw new ValidationException("Request body must include a non-empty 'items' array of item names.");
        }
        List<String> items = new ArrayList<>();
        for (Object o : (List<?>) itemsRaw) {
            if (o instanceof String && !((String) o).isBlank()) {
                items.add((String) o);
            }
            if (items.size() >= MAX_ITEMS_PER_BASKET) break;
        }
        if (items.isEmpty()) {
            throw new ValidationException("Request body's 'items' array must contain at least one non-blank item name.");
        }

        Object cityRaw = request.get("city");
        String city = (cityRaw instanceof String && !((String) cityRaw).isBlank()) ? ((String) cityRaw).trim() : null;

        BasketPlanner.PlanResult result = planner.plan(items, city);

        Map<String, Object> responseBody = new LinkedHashMap<>();
        responseBody.put("itemsRequested", result.itemsRequested);

        List<Map<String, Object>> storeOptions = new ArrayList<>();
        for (BasketPlanner.StoreOption option : result.singleStoreOptions) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("retailer", option.retailer);
            o.put("total", round2(option.total));
            o.put("itemsFound", option.itemsFound);
            o.put("itemsRequested", option.itemsRequested);
            o.put("fullCoverage", option.isFullCoverage());
            o.put("picks", picksToJson(option.picks));
            storeOptions.add(o);
        }
        responseBody.put("singleStoreOptions", storeOptions);

        Map<String, Object> split = new LinkedHashMap<>();
        split.put("total", round2(result.splitPlan.total));
        split.put("itemsFound", result.splitPlan.itemsFound);
        split.put("storeCount", result.splitPlan.storeCount());
        split.put("picks", picksToJson(result.splitPlan.picks));
        Map<String, Object> byRetailer = new LinkedHashMap<>();
        result.splitPlan.totalsByRetailer.forEach((retailer, total) -> byRetailer.put(retailer, round2(total)));
        split.put("totalsByRetailer", byRetailer);
        responseBody.put("splitPlan", split);

        responseBody.put("savingsVsBestFullCoverageStore",
                result.savingsVsBestFullCoverageStore == null ? null : round2(result.savingsVsBestFullCoverageStore));

        HttpUtil.sendJson(exchange, 200, responseBody);
    }

    private List<Map<String, Object>> picksToJson(List<BasketPlanner.ItemPick> picks) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (BasketPlanner.ItemPick pick : picks) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("query", pick.query);
            if (pick.offer != null) {
                p.put("found", true);
                p.put("offer", CompareHandler.toJson(pick.offer));
            } else {
                p.put("found", false);
                p.put("offer", null);
            }
            out.add(p);
        }
        return out;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
