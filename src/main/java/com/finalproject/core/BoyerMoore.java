package com.finalproject.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Frequency Count feature: the Boyer-Moore string search algorithm
 * (bad-character heuristic), used to count how many times a word/product
 * actually occurs in the underlying document text - distinct from Search
 * Frequency ({@link SearchFrequencyTracker}), which counts how many times a
 * client has *searched* for a word, not how many times it textually
 * occurs.
 *
 * Boyer-Moore scans the pattern right-to-left against the text and, on a
 * mismatch, uses the bad-character table to skip ahead by more than one
 * character at a time - in the common case this is faster than a naive
 * left-to-right scan, which is the whole point of using it here instead of
 * {@code String.indexOf} in a loop.
 */
public final class BoyerMoore {

    private BoyerMoore() {
    }

    /**
     * Returns the 0-based starting index of every (case-insensitive,
     * non-overlapping) occurrence of {@code pattern} in {@code text}.
     */
    public static List<Integer> findAllOccurrences(String pattern, String text) {
        List<Integer> positions = new ArrayList<>();
        if (pattern == null || pattern.isEmpty() || text == null || text.isEmpty()) {
            return positions;
        }
        String p = pattern.toLowerCase(Locale.ROOT);
        String t = text.toLowerCase(Locale.ROOT);
        int m = p.length();
        int n = t.length();
        if (m > n) {
            return positions;
        }

        int[] badChar = buildBadCharTable(p);

        int shift = 0;
        while (shift <= n - m) {
            int j = m - 1;
            while (j >= 0 && p.charAt(j) == t.charAt(shift + j)) {
                j--;
            }
            if (j < 0) {
                positions.add(shift);
                // Full match: look at the character just past the match (if any)
                // to decide how far we can safely jump ahead for the next search.
                shift += (shift + m < n) ? Math.max(1, m - badChar[t.charAt(shift + m) & 0xFF]) : 1;
            } else {
                int lastOccurrence = badChar[t.charAt(shift + j) & 0xFF];
                shift += Math.max(1, j - lastOccurrence);
            }
        }
        return positions;
    }

    public static int countOccurrences(String pattern, String text) {
        return findAllOccurrences(pattern, text).size();
    }

    /** Last index at which each character appears in {@code pattern}, or -1 if it never does. */
    private static int[] buildBadCharTable(String pattern) {
        int[] table = new int[256];
        Arrays.fill(table, -1);
        for (int i = 0; i < pattern.length(); i++) {
            table[pattern.charAt(i) & 0xFF] = i;
        }
        return table;
    }
}
