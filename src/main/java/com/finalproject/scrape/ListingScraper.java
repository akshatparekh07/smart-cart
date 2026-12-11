// File summary (Akshat Parekh): Scrapes a grocery-deal source over plain HTTP: finds price tokens, takes the words before each as the product name, and keeps groceries only.
package com.finalproject.scrape;

import com.finalproject.crawl.CrawledPage;
import com.finalproject.crawl.WebCrawler;
import com.finalproject.data.CategoryClassifier;
import com.finalproject.model.GroceryItem;
import com.finalproject.parse.HtmlParser;
import com.finalproject.regex.PriceFinder;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Structured extraction for one live grocery-deal source. Reuses the
 * existing Web Crawler + HTML Parser features to fetch pages, then applies
 * the Pattern Finding feature's price regex to locate every price-looking
 * token on the page and takes the words immediately before it as a
 * candidate product name - the same shape of record ("name" + "price_text")
 * as the bundled CSV dataset, without needing a hand-written parser per
 * site (useful since these deal-aggregator sites restyle their markup
 * often, and in a restricted/sandboxed network they may be unreachable at
 * all).
 *
 * Error handling is the whole point of this class: {@link #scrape} is
 * guaranteed to never throw. Any failure - DNS/network failure, timeout,
 * a blocked/Cloudflare response, malformed HTML, an unexpected runtime
 * error - is captured in the returned {@link SourceResult} instead, so one
 * bad source can never take down a scheduled run or the other four
 * sources.
 */
public final class ListingScraper {

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");

    private static final int MAX_PAGES_PER_SOURCE = 6;
    private static final int MAX_ITEMS_PER_PAGE = 40;
    private static final int NAME_WINDOW_CHARS = 110;
    private static final int MAX_NAME_WORDS = 7;
    private static final int MIN_NAME_LENGTH = 3;
    // How far (in characters of the flattened page text) to look for an
    // image marker before trusting it belongs to a given matched price.
    // Wider than NAME_WINDOW_CHARS because a product photo in real markup
    // often sits noticeably further from its price than the name text does
    // (e.g. image, then title, then price, each in their own element) -
    // this is a deliberately generous "same product card" radius, not an
    // exact DOM relationship, since this parser has no DOM to check against.
    private static final int IMAGE_WINDOW_CHARS = 600;

    private final WebCrawler webCrawler = new WebCrawler();

    public static final class ScrapeOutcome {
        public final SourceResult result;
        public final List<GroceryItem> items;

        ScrapeOutcome(SourceResult result, List<GroceryItem> items) {
            this.result = result;
            this.items = items;
        }
    }

    /** Never throws. Any problem scraping this source is reported inside the returned result, not as an exception. */
    public ScrapeOutcome scrape(ScrapeSource source) {
        long start = System.currentTimeMillis();
        List<GroceryItem> items = new ArrayList<>();
        int pagesCrawled = 0;
        int pagesSkipped = 0;
        String errorMessage = null;
        boolean success = false;

        try {
            WebCrawler.CrawlResult crawlResult = webCrawler.crawl(source.getUrl(), MAX_PAGES_PER_SOURCE, true);
            pagesCrawled = crawlResult.pages.size();
            pagesSkipped = crawlResult.skipped.size();

            if (pagesCrawled == 0) {
                errorMessage = pagesSkipped > 0
                        ? "Could not reach " + source.getUrl() + " (" + firstReason(crawlResult.skipped) + ")"
                        : "No pages were returned for " + source.getUrl();
                // The underlying WebCrawler already swallows per-page failures (it's designed
                // to never abort a crawl over one bad page), so this is the one place that
                // failure becomes visible in the server log instead of only in the API response.
                final String loggedReason = errorMessage;
                LOGGER.warning(() -> loggedReason);
            } else {
                int sequence = 1;
                for (CrawledPage page : crawlResult.pages) {
                    try {
                        List<GroceryItem> fromPage = extractFromPage(source, page, sequence);
                        items.addAll(fromPage);
                        sequence += fromPage.size();
                    } catch (Exception pageEx) {
                        // One unreadable/odd page must never sink the whole source.
                        LOGGER.log(Level.FINE, "Skipping unparsable page while scraping "
                                + source.getDisplayName() + ": " + page.getUrl(), pageEx);
                        pagesSkipped++;
                    }
                }
                success = true; // reached the site; zero matched items is still a "success", just nothing found
            }
        } catch (Exception e) {
            // Network failure, invalid/blocked host, timeout, or any other failure mode of the
            // underlying crawler. This is the expected/common case on a locked-down network
            // (e.g. a CI sandbox) - it must degrade to a reported failure, never a crash.
            errorMessage = describeFailure(source, e);
            LOGGER.log(Level.WARNING, "Scrape failed for " + source.getDisplayName(), e);
        } catch (Throwable t) {
            // Belt-and-braces against anything truly unexpected (e.g. a bug in a future change
            // to this class) so a single source can never crash a scheduled run.
            errorMessage = describeFailure(source, new Exception(t));
            LOGGER.log(Level.SEVERE, "Unexpected error scraping " + source.getDisplayName(), t);
        }

        long durationMs = System.currentTimeMillis() - start;
        SourceResult result = new SourceResult(source.getKey(), source.getDisplayName(), source.getUrl(),
                success, items.size(), pagesCrawled, pagesSkipped, errorMessage, durationMs);
        return new ScrapeOutcome(result, items);
    }

    private String firstReason(List<String> skipped) {
        return skipped.isEmpty() ? "unknown reason" : skipped.get(0);
    }

    private String describeFailure(ScrapeSource source, Exception e) {
        String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        return "Could not scrape " + source.getDisplayName() + " (" + source.getUrl() + "): " + reason;
    }

    /**
     * Package-visible (not private) so {@link RetailerBrowserScraper} can
     * reuse the exact same price/name extraction heuristic on a page it
     * got from rendering JavaScript in a real browser, instead of this
     * class's own plain-HTTP fetch - one extraction rule for every source,
     * regardless of how its HTML was obtained.
     */
    static List<GroceryItem> extractFromPage(ScrapeSource source, CrawledPage page, int startSequence) {
        List<GroceryItem> found = new ArrayList<>();
        String text = page.getText();
        if (text == null || text.isBlank()) {
            return found;
        }

        List<int[]> markerSpans = findImageMarkerSpans(text);
        List<PriceFinder.PriceMatch> matches = PriceFinder.findMatches(text);
        int sequence = startSequence;
        int previousMatchEnd = 0;
        for (PriceFinder.PriceMatch match : matches) {
            if (found.size() >= MAX_ITEMS_PER_PAGE) break;
            // Neither a name nor an image is allowed to reach back past the
            // previous matched price - without this, a dense grid of
            // adjacent items (several product cards close together, as a
            // real flyer page often is) lets one item's name/photo bleed
            // into the next one's record, or a later item with no image of
            // its own silently inherit an earlier item's image instead of
            // correctly getting none.
            int hardStart = Math.max(0, previousMatchEnd);
            String candidateName = extractNameBefore(text, match.start, hardStart, markerSpans);
            String imageUrl = com.finalproject.data.GroceryCatalog.SHOW_SCRAPED_IMAGES
                    ? findNearestImageUrl(text, match.start, hardStart, markerSpans) : null;
            previousMatchEnd = match.end;
            if (candidateName == null) continue;
            // Grocery-only: pages from deal/coupon sites also contain gadgets, travel, contests
            // and page chrome with prices on them - skip anything that isn't a grocery product.
            if (!CategoryClassifier.looksLikeGrocery(new GroceryItem("", candidateName, "", "", "", "", "", ""))) continue;

            String recordId = "SC-" + source.getKey() + "-" + sequence++;
            found.add(new GroceryItem(
                    recordId,
                    candidateName,
                    source.getDisplayName(),
                    "",
                    "",
                    match.text,
                    "",
                    page.getUrl(),
                    imageUrl
            ));
        }
        return found;
    }

    /**
     * Every inline image-URL marker {@code HtmlParser} left in the
     * flattened text (see that class's Javadoc), as {@code [markStart,
     * markEndExclusive]} character spans in document order. Computed once
     * per page (not once per matched price) so both {@link
     * #findNearestImageUrl} and {@link #extractNameBefore} agree on exactly
     * which character ranges are marker content - critical once a
     * fixed-size text window (see {@link #NAME_WINDOW_CHARS}/{@link
     * #IMAGE_WINDOW_CHARS}) can start or end in the *middle* of a marker:
     * scanning a window in isolation can't tell it's mid-marker, but a
     * span computed from the whole page can.
     */
    private static List<int[]> findImageMarkerSpans(String text) {
        List<int[]> spans = new ArrayList<>();
        int from = 0;
        while (true) {
            int markStart = text.indexOf(HtmlParser.IMG_MARK_START, from);
            if (markStart < 0) break;
            int markEnd = text.indexOf(HtmlParser.IMG_MARK_END, markStart + 1);
            if (markEnd < 0) break; // an unterminated marker should never happen, but never trust it blindly
            spans.add(new int[] {markStart, markEnd + 1});
            from = markEnd + 1;
        }
        return spans;
    }

    /**
     * Looks backward from a matched price's position for the nearest inline
     * image marker within {@link #IMAGE_WINDOW_CHARS}. Returns {@code null}
     * - never a guess - if none is close enough, so a product simply gets
     * no thumbnail rather than a wrong one borrowed from an unrelated part
     * of the page. Looking backward only (not forward) mirrors {@link
     * #extractNameBefore}'s own assumption that a product's name/photo
     * precede its price in reading order, which held for every real page
     * this was checked against during development.
     */
    private static String findNearestImageUrl(String text, int priceStart, int hardStart, List<int[]> markerSpans) {
        int windowStart = Math.max(hardStart, priceStart - IMAGE_WINDOW_CHARS);
        for (int i = markerSpans.size() - 1; i >= 0; i--) {
            int[] span = markerSpans.get(i);
            if (span[1] > priceStart) continue;     // a marker after this price can't be "before" it
            if (span[0] < windowStart) return null;  // nearest candidate is already outside the window - give up
            String url = text.substring(span[0] + 1, span[1] - 1).trim();
            if (!url.isEmpty()) return url;
        }
        return null;
    }

    /**
     * Heuristic "product name" extraction: the HTML parser flattens a page
     * to single-spaced plain text (no line breaks survive stripping), so we
     * take the last few words immediately before a matched price rather
     * than relying on punctuation/newline boundaries that won't be there.
     * Any character that falls inside an image marker span (even one that
     * only partially overlaps this window) is excluded, so a thumbnail's
     * raw URL text never leaks into a displayed product name.
     */
    private static String extractNameBefore(String text, int priceStart, int hardStart, List<int[]> markerSpans) {
        int windowStart = Math.max(hardStart, priceStart - NAME_WINDOW_CHARS);
        StringBuilder windowBuilder = new StringBuilder(priceStart - windowStart);
        int cursor = windowStart;
        for (int[] span : markerSpans) {
            if (span[1] <= windowStart || span[0] >= priceStart) continue; // doesn't overlap this window at all
            int overlapStart = Math.max(span[0], windowStart);
            int overlapEnd = Math.min(span[1], priceStart);
            if (overlapStart > cursor) {
                windowBuilder.append(text, cursor, overlapStart);
            }
            cursor = Math.max(cursor, overlapEnd);
        }
        if (cursor < priceStart) {
            windowBuilder.append(text, cursor, priceStart);
        }
        String before = windowBuilder.toString().trim();
        if (before.isEmpty()) return null;

        String[] words = before.split("\\s+");
        int take = Math.min(words.length, MAX_NAME_WORDS);
        StringBuilder sb = new StringBuilder();
        for (int i = words.length - take; i < words.length; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(words[i]);
        }

        String name = sb.toString().trim()
                .replaceAll("^[^A-Za-z0-9]+", "")
                .replaceAll("[^A-Za-z0-9]+$", "");
        if (name.length() < MIN_NAME_LENGTH) return null;

        // Reject candidates that are mostly punctuation/digits (nav
        // breadcrumbs, pagination, cookie banners, etc.) rather than an
        // actual product name.
        long letters = name.chars().filter(Character::isLetter).count();
        if (letters < name.length() / 3) return null;

        return name;
    }
}
