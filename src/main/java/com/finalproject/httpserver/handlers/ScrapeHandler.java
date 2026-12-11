package com.finalproject.httpserver.handlers;

import com.finalproject.httpserver.HttpUtil;
import com.finalproject.scrape.ScrapeJsonStore;
import com.finalproject.scrape.ScrapeRunReport;
import com.finalproject.scrape.ScrapeScheduler;
import com.finalproject.scrape.ScrapeSource;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Exposes the live-scraping feature over REST: current status, an on-demand
 * trigger (useful for forcing an immediate scan - e.g. during a live demo,
 * without waiting for the automatic loop), the fixed list of data sources,
 * and a short history of past runs read back from disk.
 *
 * Scraping itself is now fully automatic - no fixed weekly schedule and no
 * manual click required for it to happen at all. See {@link ScrapeScheduler}'s
 * class Javadoc for the three triggers (boot, the recurring background
 * loop, and every search), of which this handler's {@link #run} is only
 * the optional manual one.
 */
public final class ScrapeHandler {

    private final ScrapeScheduler scheduler;
    private final ScrapeJsonStore store;

    public ScrapeHandler(ScrapeScheduler scheduler, ScrapeJsonStore store) {
        this.scheduler = scheduler;
        this.store = store;
    }

    public void status(HttpExchange exchange) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("running", scheduler.isRunning());
        ScrapeRunReport last = scheduler.getLastReport();
        body.put("lastRun", last == null ? null : last.toJson());
        body.put("trigger", "Fully automatic - scrapes in the background on its own every few minutes, "
                + "plus immediately on every search, with no clicking required. "
                + "\"Scan All Sources Now\" below is just an optional way to force one right now.");
        body.put("sources", sourcesJson());
        HttpUtil.sendJson(exchange, 200, body);
    }

    public void sources(HttpExchange exchange) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sources", sourcesJson());
        HttpUtil.sendJson(exchange, 200, body);
    }

    public void run(HttpExchange exchange) throws Exception {
        scheduler.triggerManualRun(); // throws ConflictException (409, handled by ApiHandler) if already running
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", "Scrape started - check /api/scrape/status for progress.");
        body.put("sourceCount", ScrapeSource.values().length);
        HttpUtil.sendJson(exchange, 202, body);
    }

    public void history(HttpExchange exchange) throws Exception {
        Map<String, String> params = HttpUtil.queryParams(exchange);
        int limit = HttpUtil.optionalIntParam(params, "limit", 10, 1, 100);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("runs", store.listHistory(limit));
        HttpUtil.sendJson(exchange, 200, body);
    }

    private List<Map<String, Object>> sourcesJson() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (ScrapeSource source : ScrapeSource.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", source.getKey());
            m.put("displayName", source.getDisplayName());
            m.put("url", source.getUrl());
            list.add(m);
        }
        return list;
    }
}
