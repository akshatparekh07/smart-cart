package com.finalproject.scrape;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The outcome of scraping a single source during one run. Always
 * constructed, never thrown - a failed source is represented as data
 * (success=false + errorMessage), not an exception, so one bad source can
 * never interrupt the rest of a run or the caller that reads the report.
 */
public final class SourceResult {
    private final String key;
    private final String displayName;
    private final String url;
    private final boolean success;
    private final int itemsFound;
    private final int pagesCrawled;
    private final int pagesSkipped;
    private final String errorMessage; // null when nothing went wrong
    private final long durationMs;

    public SourceResult(String key, String displayName, String url, boolean success, int itemsFound,
                         int pagesCrawled, int pagesSkipped, String errorMessage, long durationMs) {
        this.key = key;
        this.displayName = displayName;
        this.url = url;
        this.success = success;
        this.itemsFound = itemsFound;
        this.pagesCrawled = pagesCrawled;
        this.pagesSkipped = pagesSkipped;
        this.errorMessage = errorMessage;
        this.durationMs = durationMs;
    }

    public String getKey() {
        return key;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getUrl() {
        return url;
    }

    public boolean isSuccess() {
        return success;
    }

    public int getItemsFound() {
        return itemsFound;
    }

    public int getPagesCrawled() {
        return pagesCrawled;
    }

    public int getPagesSkipped() {
        return pagesSkipped;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("displayName", displayName);
        m.put("url", url);
        m.put("success", success);
        m.put("itemsFound", itemsFound);
        m.put("pagesCrawled", pagesCrawled);
        m.put("pagesSkipped", pagesSkipped);
        m.put("errorMessage", errorMessage);
        m.put("durationMs", durationMs);
        return m;
    }

    /**
     * Defensive parse: never throws. A malformed/unexpected entry in a saved
     * JSON file becomes a visible "unknown source" failure instead of
     * crashing the whole history/status read.
     */
    @SuppressWarnings("unchecked")
    public static SourceResult fromJson(Object raw) {
        try {
            Map<String, Object> m = (Map<String, Object>) raw;
            return new SourceResult(
                    str(m.get("key")), str(m.get("displayName")), str(m.get("url")),
                    Boolean.TRUE.equals(m.get("success")),
                    intOf(m.get("itemsFound")), intOf(m.get("pagesCrawled")), intOf(m.get("pagesSkipped")),
                    m.get("errorMessage") == null ? null : str(m.get("errorMessage")),
                    (long) intOf(m.get("durationMs"))
            );
        } catch (Exception e) {
            return new SourceResult("unknown", "Unknown source", "", false, 0, 0, 0,
                    "Could not read this source's saved result (corrupted data file)", 0);
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static int intOf(Object o) {
        return o instanceof Number ? ((Number) o).intValue() : 0;
    }
}
