package com.finalproject.core;

/**
 * Classic Levenshtein edit distance (insert / delete / substitute), used by
 * the Spell Checking feature to suggest alternative words when the exact
 * word is not found in the vocabulary Trie.
 */
public final class EditDistance {

    private EditDistance() {
    }

    public static int distance(String a, String b) {
        if (a == null || b == null) {
            throw new IllegalArgumentException("Cannot compute edit distance of a null string");
        }
        int n = a.length();
        int m = b.length();
        if (n == 0) return m;
        if (m == 0) return n;

        int[] previous = new int[m + 1];
        int[] current = new int[m + 1];
        for (int j = 0; j <= m; j++) previous[j] = j;

        for (int i = 1; i <= n; i++) {
            current[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                char cb = b.charAt(j - 1);
                int cost = (ca == cb) ? 0 : 1;
                int deletion = previous[j] + 1;
                int insertion = current[j - 1] + 1;
                int substitution = previous[j - 1] + cost;
                current[j] = Math.min(Math.min(deletion, insertion), substitution);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[m];
    }
}
