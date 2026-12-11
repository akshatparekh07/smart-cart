package com.finalproject.core.trie;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeMap;

/**
 * Trie-based inverted index: maps each word to the set of document ids that
 * contain it, so a search can jump straight to the matching documents
 * instead of scanning every document's text (the "Inverted Indexing"
 * required feature).
 *
 * This mirrors the approach used in the course's Assignment 3 / Task 6
 * (a character-by-character Trie whose terminal nodes store the owning
 * document names), generalized here into a reusable, well-documented class.
 */
public class InvertedIndexTrie {

    private static final class Node {
        final TreeMap<Character, Node> children = new TreeMap<>();
        final Set<String> documentIds = new LinkedHashSet<>();
        boolean endOfWord;
    }

    private final Node root = new Node();

    public void addWord(String word, String documentId) {
        if (word == null || word.isBlank() || documentId == null) {
            return;
        }
        String normalized = Trie.normalize(word);
        Node current = root;
        for (char c : normalized.toCharArray()) {
            current = current.children.computeIfAbsent(c, ignored -> new Node());
        }
        current.endOfWord = true;
        current.documentIds.add(documentId);
    }

    public Set<String> findDocumentsForWord(String word) {
        if (word == null || word.isBlank()) {
            return Set.of();
        }
        String normalized = Trie.normalize(word);
        Node current = root;
        for (char c : normalized.toCharArray()) {
            current = current.children.get(c);
            if (current == null) {
                return Set.of();
            }
        }
        return current.endOfWord ? new LinkedHashSet<>(current.documentIds) : Set.of();
    }
}
