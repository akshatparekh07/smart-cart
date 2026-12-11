package com.finalproject.feed;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Real Trending" (deviation, at the student's request): instead of
 * attempting to scrape Google Trends - which has no official free API, so
 * the only way to get it is an unofficial, undocumented endpoint that can
 * change or start blocking requests with no warning, including mid-demo -
 * this pulls a genuinely external, real-world "what's trending in Canadian
 * grocery deals right now" signal from SmartCanucks.ca's public RSS feed
 * (the same deals blog that already shows up as one of this project's own
 * 32 scraped data sources - see scrape/ScrapeSource.java's SMARTCANUCKS
 * entry). RSS is a
 * stable, openly published format with no API key, no login, and no
 * unofficial/reverse-engineered endpoint involved.
 *
 * This is deliberately decoupled from the real-usage search-frequency
 * Trending data (core/SearchFrequencyTracker.java, still the "real trending"
 * from the previous round) - that one is driven entirely by what people
 * actually search on this site and can never fail due to an external
 * network issue. This feed is additional, external context shown alongside
 * it, and its own failure (network down, feed format changes, site
 * unreachable) can never take the rest of Trending down with it: every
 * fetch is wrapped defensively, and the handler always has *something*
 * sensible to return - the last successfully fetched batch if one exists,
 * or a clearly-labeled "not available right now" empty state otherwise.
 *
 * A background scheduler (not unlike scrape/ScrapeScheduler.java's pattern)
 * refreshes the cached batch every {@link #REFRESH_INTERVAL}, plus once
 * immediately at startup - so nobody ever has to click anything, and a
 * slow first request is never blocked waiting on a live fetch.
 */
public final class GroceryDealsFeed {

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");
    private static final String FEED_URL = "https://www.smartcanucks.ca/feed/";
    private static final String SOURCE_LABEL = "SmartCanucks.ca";
    private static final Duration REFRESH_INTERVAL = Duration.ofMinutes(20);
    private static final int MAX_ITEMS = 10;

    private static final Pattern ITEM_PATTERN =
            Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL);
    private static final Pattern TITLE_PATTERN =
            Pattern.compile("<title>(?:<!\\[CDATA\\[(.*?)]]>|(.*?))</title>", Pattern.DOTALL);
    private static final Pattern LINK_PATTERN =
            Pattern.compile("<link>(.*?)</link>", Pattern.DOTALL);
    private static final Pattern PUB_DATE_PATTERN =
            Pattern.compile("<pubDate>(.*?)</pubDate>", Pattern.DOTALL);

    public static final class DealItem {
        public final String title;
        public final String link;
        public final String pubDate;

        DealItem(String title, String link, String pubDate) {
            this.title = title;
            this.link = link;
            this.pubDate = pubDate;
        }
    }

    public static final class Snapshot {
        public final boolean available;
        public final List<DealItem> items;
        public final Instant fetchedAt;

        private Snapshot(boolean available, List<DealItem> items, Instant fetchedAt) {
            this.available = available;
            this.items = items;
            this.fetchedAt = fetchedAt;
        }

        static Snapshot unavailable() {
            return new Snapshot(false, Collections.emptyList(), null);
        }

        static Snapshot of(List<DealItem> items) {
            return new Snapshot(true, items, Instant.now());
        }
    }

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final AtomicReference<Snapshot> cached = new AtomicReference<>(Snapshot.unavailable());
    private ScheduledExecutorService scheduler;

    public void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "grocery-deals-feed-refresh");
            t.setDaemon(true);
            return t;
        });
        // Immediate first fetch, off the request thread, so server startup
        // (and the first page load) never waits on this external network call.
        scheduler.execute(this::refreshNowQuietly);
        scheduler.scheduleWithFixedDelay(this::refreshNowQuietly,
                REFRESH_INTERVAL.toMinutes(), REFRESH_INTERVAL.toMinutes(), TimeUnit.MINUTES);
    }

    public void stop() {
        if (scheduler != null) scheduler.shutdownNow();
    }

    public Snapshot latest() {
        return cached.get();
    }

    public String sourceLabel() {
        return SOURCE_LABEL;
    }

    private void refreshNowQuietly() {
        try {
            List<DealItem> items = fetchAndParse();
            if (!items.isEmpty()) {
                cached.set(Snapshot.of(items));
            }
            // An empty parse (feed unreachable, format changed) deliberately
            // keeps whatever was cached before rather than wiping it out -
            // a stale-but-real batch is more useful than an empty panel.
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not refresh the external grocery-deals feed ("
                    + FEED_URL + "); keeping the last successfully fetched batch, if any.", e);
        }
    }

    private List<DealItem> fetchAndParse() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(FEED_URL))
                .timeout(Duration.ofSeconds(8))
                .header("User-Agent", "COMP8547-FinalProject-TrendingFeed/1.0 (+educational use)")
                .header("Accept", "application/rss+xml, application/xml;q=0.9, */*;q=0.8")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            return Collections.emptyList();
        }
        return parseItems(response.body());
    }

    /** Package-private (not private) so a unit test can feed it a canned RSS body directly. */
    static List<DealItem> parseItems(String rssXml) {
        List<DealItem> results = new ArrayList<>();
        Matcher itemMatcher = ITEM_PATTERN.matcher(rssXml);
        while (itemMatcher.find() && results.size() < MAX_ITEMS) {
            String block = itemMatcher.group(1);
            String title = firstGroup(TITLE_PATTERN, block);
            String link = firstGroup(LINK_PATTERN, block);
            String pubDate = firstGroup(PUB_DATE_PATTERN, block);
            if (title == null || title.isBlank() || link == null || link.isBlank()) {
                continue; // malformed/unexpected item shape - skip it, never let one bad item break the batch
            }
            results.add(new DealItem(decodeEntities(title.trim()), link.trim(), pubDate == null ? "" : pubDate.trim()));
        }
        return results;
    }

    private static String firstGroup(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        if (!m.find()) return null;
        for (int i = 1; i <= m.groupCount(); i++) {
            String g = m.group(i);
            if (g != null) return g;
        }
        return null;
    }

    /** Minimal entity decoding - just enough for blog-post titles (no full HTML parser needed here). */
    private static String decodeEntities(String text) {
        String result = text
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ");
        Matcher numeric = Pattern.compile("&#(\\d+);").matcher(result);
        StringBuilder sb = new StringBuilder();
        while (numeric.find()) {
            int codePoint = Integer.parseInt(numeric.group(1));
            numeric.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(codePoint))));
        }
        numeric.appendTail(sb);
        return sb.toString();
    }
}
