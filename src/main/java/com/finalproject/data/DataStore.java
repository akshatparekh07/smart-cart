package com.finalproject.data;

import com.finalproject.core.trie.Trie;
import com.finalproject.model.Document;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Central, thread-safe, in-memory store shared by every feature:
 *  - the raw {@link Document}s (from the bundled dataset and/or live crawls),
 *  - the vocabulary {@link Trie} built from all of their words (spell check
 *    suggestions for Compare Groceries' auto-correct).
 *
 * Writes (adding crawled/new documents) are serialized with a write lock so
 * the vocabulary/index can never be read mid-rebuild; reads use a shared
 * read lock so multiple API requests can be served concurrently.
 */
public final class DataStore {

    private static final Pattern WORD_PATTERN = Pattern.compile("[\\p{L}\\p{N}]+");

    private final Map<String, Document> documents = new ConcurrentHashMap<>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    private volatile Trie vocabularyTrie = new Trie();
    private volatile java.util.Set<String> vocabularyWords = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    public void loadInitialDataset(Path csvPath) {
        List<Document> initial = CsvLoader.loadQuietly(csvPath);
        for (Document doc : initial) {
            addDocument(doc);
        }
    }

    public void addDocument(Document document) {
        lock.writeLock().lock();
        try {
            documents.put(document.getId(), document);
            indexWords(document);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void addDocuments(Collection<Document> docs) {
        for (Document d : docs) addDocument(d);
    }

    private void indexWords(Document document) {
        Matcher m = WORD_PATTERN.matcher(document.getText());
        while (m.find()) {
            String word = m.group();
            vocabularyTrie.insert(word);
            vocabularyWords.add(Trie.normalize(word));
        }
        // Titles/sources carry searchable vocabulary too (e.g. product names).
        Matcher titleMatcher = WORD_PATTERN.matcher(document.getTitle());
        while (titleMatcher.find()) {
            String word = titleMatcher.group();
            vocabularyTrie.insert(word);
            vocabularyWords.add(Trie.normalize(word));
        }
    }

    public Trie getVocabularyTrie() {
        lock.readLock().lock();
        try {
            return vocabularyTrie;
        } finally {
            lock.readLock().unlock();
        }
    }

    public java.util.Set<String> getVocabularyWords() {
        lock.readLock().lock();
        try {
            return vocabularyWords;
        } finally {
            lock.readLock().unlock();
        }
    }

    public Document getDocument(String id) {
        return documents.get(id);
    }

    public Collection<Document> getAllDocuments() {
        return documents.values();
    }

    public int documentCount() {
        return documents.size();
    }
}
