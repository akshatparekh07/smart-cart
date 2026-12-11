// File summary (Akshat Parekh): Knuth-Morris-Pratt substring search used by the Search Frequency feature.
package com.finalproject.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Knuth-Morris-Pratt substring search. Used by the Search Frequency feature
 * to confirm/locate occurrences of a previously searched word efficiently
 * (no re-scanning from scratch on every character mismatch, unlike a naive
 * search), independent of the Boyer-Moore counter used for the Frequency
 * Count feature.
 */
public final class KMP {

    // Static-only utility class - never instantiated.
    private KMP() {
    }

    /** Builds the KMP "failure function" (longest proper prefix which is also a suffix). */
    private static int[] buildFailureFunction(String pattern) {
        // failure[i] will hold: for the prefix pattern[0..i], how long is the
        // longest prefix of IT that is also a suffix of it. This is what lets
        // the main search skip ahead safely on a mismatch instead of restarting.
        int[] failure = new int[pattern.length()];
        int len = 0; // length of the previous longest prefix-suffix match
        int i = 1;   // failure[0] is always 0, so start building from index 1
        while (i < pattern.length()) {
            if (pattern.charAt(i) == pattern.charAt(len)) {
                // Characters match - extend the current prefix-suffix match by one.
                failure[i++] = ++len;
            } else if (len > 0) {
                // Mismatch, but we can fall back to a shorter previously-matched
                // prefix-suffix length instead of starting over from zero.
                len = failure[len - 1];
            } else {
                // No match at all, and nowhere shorter to fall back to - this
                // position's failure value is just 0.
                failure[i++] = 0;
            }
        }
        return failure;
    }

    /** Returns every starting index where {@code pattern} occurs in {@code text} (case-insensitive). */
    public static List<Integer> findAllOccurrences(String pattern, String text) {
        // Collect every match's starting index here.
        List<Integer> matches = new ArrayList<>();
        // Nothing to search for/in if either input is missing or the pattern is empty.
        if (pattern == null || pattern.isEmpty() || text == null) {
            return matches;
        }
        // Lowercase both sides up front so the whole search is case-insensitive.
        String p = pattern.toLowerCase(Locale.ROOT);
        String t = text.toLowerCase(Locale.ROOT);
        // A pattern longer than the text itself can never match anywhere.
        if (p.length() > t.length()) {
            return matches;
        }
        // Precompute the failure function once before scanning starts.
        int[] failure = buildFailureFunction(p);
        int i = 0, j = 0; // i walks through the text, j walks through the pattern
        while (i < t.length()) {
            if (t.charAt(i) == p.charAt(j)) {
                // Characters match - advance both pointers together.
                i++;
                j++;
                if (j == p.length()) {
                    // Reached the end of the pattern - a full match was found,
                    // starting at (i - j) in the text.
                    matches.add(i - j);
                    // Fall back using the failure function so overlapping matches
                    // can still be found, instead of skipping past them.
                    j = failure[j - 1];
                }
            } else if (j > 0) {
                // Mismatch partway through the pattern - jump back using the
                // failure function instead of restarting the pattern from 0.
                j = failure[j - 1];
            } else {
                // Mismatch right at the start of the pattern - just move forward
                // in the text by one character and try again.
                i++;
            }
        }
        // Return every starting index where a full match was found.
        return matches;
    }

    public static int countOccurrences(String pattern, String text) {
        // Reuse findAllOccurrences and just report how many there were.
        return findAllOccurrences(pattern, text).size();
    }
}
