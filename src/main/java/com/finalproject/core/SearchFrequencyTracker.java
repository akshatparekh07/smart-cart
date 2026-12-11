// File summary (Akshat Parekh): Thread-safe HashMap that counts how many times each word has been searched; uses KMP to check a word in optional reference text.
package com.finalproject.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Search Frequency feature: remembers how many times each word has been
 * searched for by a client of this API (not how many times it appears in a
 * document - that is Frequency Count / Boyer-Moore's job). Uses a
 * thread-safe HashMap, as the assignment specifies, and KMP purely to
 * confirm/locate the word inside an optional reference text when one is
 * supplied.
 */
public class SearchFrequencyTracker {

    // ConcurrentHashMap, not a plain HashMap - the embedded HTTP server can handle
    // multiple requests on different threads at once, so this map needs to be
    // safe against two searches being recorded at the exact same moment.
    private final Map<String, Integer> searchCounts = new ConcurrentHashMap<>();

    public static final class SearchResult {
        public final String word;                                 // the normalized word that was searched
        public final int totalSearches;                            // running total for that word, after this search
        public final List<Integer> occurrenceIndexesInReferenceText; // where it was found, if reference text was given

        SearchResult(String word, int totalSearches, List<Integer> occurrenceIndexesInReferenceText) {
            this.word = word;
            this.totalSearches = totalSearches;
            this.occurrenceIndexesInReferenceText = occurrenceIndexesInReferenceText;
        }
    }

    public SearchResult recordSearch(String word, String optionalReferenceText) {
        // Refuse to record a blank/missing word - nothing meaningful to count.
        if (word == null || word.isBlank()) {
            throw new com.finalproject.common.ValidationException("Word to search cannot be blank");
        }
        // Normalize so "Milk", "milk", " milk " all count as the same term.
        String normalized = word.trim().toLowerCase();
        // Atomically "increment if present, else insert 1" - avoids a race condition
        // that a separate get() then put() could have under concurrent requests.
        int updatedCount = searchCounts.merge(normalized, 1, Integer::sum);

        // If reference text was supplied, use KMP to find every index where the
        // searched word occurs inside it; otherwise there's nothing to locate.
        List<Integer> positions = (optionalReferenceText == null || optionalReferenceText.isBlank())
                ? List.of()
                : KMP.findAllOccurrences(normalized, optionalReferenceText);

        // Package up the word, its new running total, and where it was found (if anywhere).
        return new SearchResult(normalized, updatedCount, positions);
    }

    public int getFrequency(String word) {
        // Same validation as recordSearch - a blank word has no meaningful frequency.
        if (word == null || word.isBlank()) {
            throw new com.finalproject.common.ValidationException("Word cannot be blank");
        }
        // Look up the normalized word's count, defaulting to 0 if it's never been searched.
        return searchCounts.getOrDefault(word.trim().toLowerCase(), 0);
    }

    /** All tracked words, sorted by search count descending. */
    public Map<String, Integer> getAllSearchFrequencies() {
        // LinkedHashMap preserves insertion order, which lets us control exactly
        // the order results come back in (highest count first) for the caller.
        Map<String, Integer> sorted = new LinkedHashMap<>();
        searchCounts.entrySet().stream()
                // Sort by count descending first...
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        // ...then alphabetically by word, to break ties deterministically.
                        .thenComparing(Map.Entry.comparingByKey()))
                // Rebuild the sorted entries into the LinkedHashMap we return.
                .forEach(e -> sorted.put(e.getKey(), e.getValue()));
        return sorted;
    }
}
