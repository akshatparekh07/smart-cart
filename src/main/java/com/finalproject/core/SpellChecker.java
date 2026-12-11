package com.finalproject.core;

import com.finalproject.core.trie.Trie;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Spell Checking feature: existence is checked in O(word length) via the
 * vocabulary Trie; if the word is unknown, alternative suggestions are
 * ranked by Levenshtein edit distance against the known vocabulary, as
 * required by the assignment ("Edit distance algorithm can be used to
 * compare the user's input with existing word from source files").
 */
public class SpellChecker {

    private final Trie vocabularyTrie;
    private final Set<String> vocabularyWords;
    private final int maxSuggestions;
    private final int maxEditDistance;

    public SpellChecker(Trie vocabularyTrie, Set<String> vocabularyWords) {
        this(vocabularyTrie, vocabularyWords, 5, 3);
    }

    public SpellChecker(Trie vocabularyTrie, Set<String> vocabularyWords, int maxSuggestions, int maxEditDistance) {
        this.vocabularyTrie = vocabularyTrie;
        this.vocabularyWords = vocabularyWords;
        this.maxSuggestions = maxSuggestions;
        this.maxEditDistance = maxEditDistance;
    }

    public static final class Result {
        public final boolean exists;
        public final List<String> suggestions;

        Result(boolean exists, List<String> suggestions) {
            this.exists = exists;
            this.suggestions = suggestions;
        }
    }

    public Result check(String word) {
        if (word == null || word.isBlank()) {
            throw new com.finalproject.common.ValidationException("Word to spell-check cannot be blank");
        }
        String normalized = Trie.normalize(word.trim());
        if (vocabularyTrie.contains(normalized)) {
            return new Result(true, List.of());
        }

        List<String> candidates = new ArrayList<>();
        for (String known : vocabularyWords) {
            int distance = EditDistance.distance(normalized, known);
            if (distance <= maxEditDistance) {
                candidates.add(known);
            }
        }
        candidates.sort(Comparator
                .comparingInt((String w) -> EditDistance.distance(normalized, w))
                .thenComparing(Comparator.naturalOrder()));

        List<String> suggestions = candidates.size() > maxSuggestions
                ? candidates.subList(0, maxSuggestions)
                : candidates;
        return new Result(false, suggestions);
    }
}
