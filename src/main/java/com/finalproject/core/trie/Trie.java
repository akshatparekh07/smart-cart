package com.finalproject.core.trie;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * A plain vocabulary Trie: supports inserting words, checking existence, and
 * collecting every known word that starts with a given prefix. Backs both
 * the Spell Checking feature (existence check) and the Word Completion
 * feature (prefix search).
 *
 * All words are normalized to lowercase so lookups are case-insensitive,
 * which matches how the rest of the system (frequency counting, search
 * tracking) treats text.
 */
public class Trie {

    private static final class Node {
        final TreeMap<Character, Node> children = new TreeMap<>();
        boolean endOfWord;
    }

    private final Node root = new Node();
    private int size = 0;

    public void insert(String word) {
        if (word == null || word.isBlank()) {
            return;
        }
        String normalized = normalize(word);
        Node current = root;
        for (char c : normalized.toCharArray()) {
            current = current.children.computeIfAbsent(c, ignored -> new Node());
        }
        if (!current.endOfWord) {
            current.endOfWord = true;
            size++;
        }
    }

    public boolean contains(String word) {
        if (word == null || word.isBlank()) {
            return false;
        }
        Node node = findNode(normalize(word));
        return node != null && node.endOfWord;
    }

    /** Returns up to {@code limit} words (alphabetical) that start with {@code prefix}. */
    public List<String> wordsWithPrefix(String prefix, int limit) {
        List<String> results = new ArrayList<>();
        if (prefix == null) {
            return results;
        }
        String normalized = normalize(prefix);
        Node node = findNode(normalized);
        if (node == null) {
            return results;
        }
        collect(node, new StringBuilder(normalized), results, limit);
        return results;
    }

    public int size() {
        return size;
    }

    private Node findNode(String word) {
        Node current = root;
        for (char c : word.toCharArray()) {
            current = current.children.get(c);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    private void collect(Node node, StringBuilder prefix, List<String> results, int limit) {
        if (results.size() >= limit) {
            return;
        }
        if (node.endOfWord) {
            results.add(prefix.toString());
        }
        for (var entry : node.children.entrySet()) {
            if (results.size() >= limit) {
                return;
            }
            prefix.append(entry.getKey());
            collect(entry.getValue(), prefix, results, limit);
            prefix.setLength(prefix.length() - 1);
        }
    }

    public static String normalize(String word) {
        return word.toLowerCase(Locale.ROOT);
    }
}
