// File summary (Akshat Parekh): Regex that finds prices such as $12.34 or 12.34 CAD in free text; the scrapers use it to locate prices on pages.
package com.finalproject.regex;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pattern Finding feature: extracts prices (e.g. $12.34 or 12.34 CAD) from free text. */
public final class PriceFinder {
    // Static-only utility class - never instantiated.
    private PriceFinder() {}

    // A dollar-style amount: 1-3 digits, optional thousands-commas (1,234),
    // optional 2-decimal cents. Reused in both branches of PRICE below.
    private static final String AMOUNT = "\\d{1,3}(?:,\\d{3})*(?:\\.\\d{2})?";
    // Matches either "$" followed by an amount (with no digit right after, so we
    // don't cut a longer number short), OR a bare amount followed by a known
    // currency code like "CAD"/"USD"/"EUR"/"GBP".
    private static final Pattern PRICE = Pattern.compile(
            "(?<!\\d)(?:\\$" + AMOUNT + "(?!\\d)" + "|" + AMOUNT + "\\s?(?:CAD|USD|EUR|GBP)\\b)"
    );

    public static List<String> extractPrices(String sourceText) {
        // Collect every matched price as plain text.
        List<String> found = new ArrayList<>();
        // Nothing to search if the text is null.
        if (sourceText == null) return found;
        // Walk through the string, grabbing every price match in turn.
        Matcher m = PRICE.matcher(sourceText);
        while (m.find()) found.add(m.group());
        // Hand the list of price strings back to the caller.
        return found;
    }

    /** One matched price token plus its position in the source text. */
    public static final class PriceMatch {
        public final String text;  // the matched price text itself, e.g. "$12.34"
        public final int start;    // index in sourceText where the match begins
        public final int end;      // index in sourceText where the match ends

        public PriceMatch(String text, int start, int end) {
            this.text = text;
            this.start = start;
            this.end = end;
        }
    }

    /**
     * Same price pattern as {@link #extractPrices}, but also reports where
     * each match sits in the source text. Used by the live grocery scraper
     * to pull out whatever text sits immediately before a price - a cheap
     * but effective heuristic for "product name" on pages we don't have a
     * hand-written per-site parser for.
     */
    public static List<PriceMatch> findMatches(String sourceText) {
        // Collect every match, this time keeping its position alongside the text.
        List<PriceMatch> found = new ArrayList<>();
        // Null input means no matches to return.
        if (sourceText == null) return found;
        // Scan the string, recording each match's text plus its start/end index.
        Matcher m = PRICE.matcher(sourceText);
        while (m.find()) found.add(new PriceMatch(m.group(), m.start(), m.end()));
        // Return the position-aware list - the scraper uses the positions to look
        // backward in the page text for a likely product name next to each price.
        return found;
    }
}
