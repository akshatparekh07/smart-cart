// File summary (Akshat Parekh): Summary object for one full scrape run (totals and per-source results).
package com.finalproject.scrape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Summary of one full scrape run across every configured source. */
public final class ScrapeRunReport {
    private final String runId;
    private final String startedAt;
    private final String finishedAt;
    private final int totalItems;
    private final List<SourceResult> sources;

    public ScrapeRunReport(String runId, String startedAt, String finishedAt, int totalItems,
                            List<SourceResult> sources) {
        this.runId = runId;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.totalItems = totalItems;
        this.sources = sources == null ? new ArrayList<>() : sources;
    }

    public String getRunId() {
        return runId;
    }

    public String getStartedAt() {
        return startedAt;
    }

    public String getFinishedAt() {
        return finishedAt;
    }

    public int getTotalItems() {
        return totalItems;
    }

    public List<SourceResult> getSources() {
        return sources;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runId", runId);
        m.put("startedAt", startedAt);
        m.put("finishedAt", finishedAt);
        m.put("totalItems", totalItems);
        List<Object> sourcesJson = new ArrayList<>();
        for (SourceResult s : sources) {
            sourcesJson.add(s.toJson());
        }
        m.put("sources", sourcesJson);
        return m;
    }

    /** Defensive: an unreadable/missing field falls back to a safe default rather than throwing. */
    public static ScrapeRunReport fromJson(Map<String, Object> m) {
        List<SourceResult> sources = new ArrayList<>();
        Object rawSources = m == null ? null : m.get("sources");
        if (rawSources instanceof List) {
            for (Object o : (List<?>) rawSources) {
                sources.add(SourceResult.fromJson(o));
            }
        }
        int totalItems = (m != null && m.get("totalItems") instanceof Number)
                ? ((Number) m.get("totalItems")).intValue() : 0;
        return new ScrapeRunReport(
                str(m, "runId"), str(m, "startedAt"), str(m, "finishedAt"), totalItems, sources);
    }

    private static String str(Map<String, Object> m, String key) {
        Object v = m == null ? null : m.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    public static ScrapeRunReport empty() {
        return new ScrapeRunReport("", "", "", 0, new ArrayList<>());
    }
}
