// File summary (Akshat Parekh): Scrapes sites that need a real browser: renders the page in headless Chrome, then runs the same price and name extraction.
package com.finalproject.scrape;

import com.finalproject.common.CrawlException;
import com.finalproject.crawl.CrawledPage;
import com.finalproject.model.GroceryItem;
import com.finalproject.parse.HtmlParser;
import com.finalproject.parse.ParsedPage;

import java.net.http.HttpClient;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Scrapes a {@link ScrapeSource} whose {@link ScrapeSource#needsBrowser()}
 * is true: renders its page in a real headless browser ({@link
 * ChromeSession}) instead of {@link ListingScraper}'s plain HTTP GET, then
 * runs the exact same price/name extraction heuristic
 * ({@link ListingScraper#extractFromPage}) on the rendered HTML - so a
 * browser-rendered source and a plain-HTTP source end up in the same
 * {@link GroceryItem} shape, scraped by the same rule.
 *
 * One browser process is reused across every browser-based source, and
 * across every run (starting it is the slow part - a few seconds - so
 * starting a fresh one per source, or per automatic run, would waste that
 * cost every few minutes for no benefit); {@link ScrapeScheduler} owns a
 * single long-lived instance of this class and closes it in {@code stop()}.
 * If the browser dies or gets into a bad state partway through a source,
 * this class closes that session and starts a fresh one the next time
 * it's needed, so one confused page can't sink every retailer source
 * after it, or every future run.
 *
 * Like {@link ListingScraper}, {@link #scrape} is guaranteed to never
 * throw - any failure (no browser installed, the page didn't finish
 * loading, a bot-detection wall even a real browser couldn't get past,
 * anything else) is captured in the returned {@link ListingScraper.ScrapeOutcome}'s
 * {@link SourceResult} instead, exactly like every other source.
 */
final class RetailerBrowserScraper implements AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");

    // How long to let a page sit after navigation before reading its HTML,
    // so client-side JavaScript has time to fetch and render the offers.
    // These sites load their listings asynchronously; there's no reliable,
    // site-agnostic "now the offers are in the DOM" signal without
    // per-site selectors (which would defeat the point of reusing one
    // generic extraction heuristic for every source), so this is a fixed
    // wait - generous enough for a typical page, at the cost of a few
    // seconds per retailer source each run.
    private static final long RENDER_WAIT_MILLIS = 4000;

    private final HttpClient http = HttpClient.newHttpClient();
    private final Path browser = ChromeSession.findBrowser();
    private ChromeSession session;

    /** Never throws. Any problem rendering/scraping this source is reported inside the returned result. */
    ListingScraper.ScrapeOutcome scrape(ScrapeSource source) {
        long start = System.currentTimeMillis();
        List<GroceryItem> items = new ArrayList<>();
        String errorMessage = null;
        boolean success = false;

        try {
            if (browser == null) {
                throw new CrawlException("No Chrome, Chromium or Edge was found on this machine "
                        + "(checked the SMARTCART_CHROME environment variable, the usual install "
                        + "locations, and PATH) - " + source.getDisplayName() + " needs a real "
                        + "browser to render its JavaScript and can't be scraped without one.");
            }
            ensureSession();
            session.navigate(source.getUrl());
            Thread.sleep(RENDER_WAIT_MILLIS);
            Object rendered = session.evaluate("document.documentElement.outerHTML");
            String html = rendered == null ? "" : rendered.toString();
            if (html.isBlank()) {
                errorMessage = "The rendered page was empty for " + source.getUrl();
            } else {
                ParsedPage parsed = HtmlParser.parse(html, source.getUrl());
                CrawledPage page = new CrawledPage(source.getUrl(), parsed.getTitle(), parsed.getText(), 200);
                items.addAll(ListingScraper.extractFromPage(source, page, 1));
                success = true; // the browser rendered a page; zero matched items is still a "success"
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            errorMessage = "Cancelled while waiting for " + source.getDisplayName() + " to render.";
        } catch (Exception e) {
            errorMessage = "Could not render " + source.getDisplayName() + " (" + source.getUrl() + "): "
                    + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            // A single quiet line, no stack trace - matches how ListingScraper logs the
            // same kind of routine per-source failure. A site timing out or refusing a
            // headless browser is an expected, recurring condition for a handful of
            // known-flaky sources (see ChromeSession's COMMAND_TIMEOUT comment), not a
            // bug each run should re-announce with nine lines of CompletableFuture
            // plumbing underneath it.
            LOGGER.warning(errorMessage);
            closeSessionQuietly(); // don't reuse a browser that may be in a bad state
        } catch (Throwable t) {
            errorMessage = "Unexpected error rendering " + source.getDisplayName() + ": " + t.getMessage();
            LOGGER.log(Level.SEVERE, errorMessage, t);
            closeSessionQuietly();
        }

        long durationMs = System.currentTimeMillis() - start;
        SourceResult result = new SourceResult(source.getKey(), source.getDisplayName(), source.getUrl(),
                success, items.size(), success ? 1 : 0, success ? 0 : 1, errorMessage, durationMs);
        return new ListingScraper.ScrapeOutcome(result, items);
    }

    private void ensureSession() throws CrawlException {
        if (session == null || !session.isAlive()) {
            session = ChromeSession.start(browser, http);
        }
    }

    private void closeSessionQuietly() {
        if (session != null) {
            try {
                session.close();
            } catch (RuntimeException ignored) {
                // already failing; nothing more useful to do with this session
            }
            session = null;
        }
    }

    /** Closes the shared browser session, if one is open, at the end of a run. */
    @Override
    public void close() {
        closeSessionQuietly();
    }
}
