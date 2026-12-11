package com.finalproject.core;

import com.finalproject.core.trie.InvertedIndexTrie;
import com.finalproject.core.trie.Trie;
import com.finalproject.model.Document;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Inverted Indexing feature: lets a word be looked up directly against the
 * set of documents containing it, instead of scanning every document's text.
 */
public class InvertedIndex {

    private static final Pattern WORD_PATTERN = Pattern.compile("[\\p{L}\\p{N}]+");

    private final InvertedIndexTrie indexTrie = new InvertedIndexTrie();
    // Distinct normalized terms indexed so far (backs indexedTermCount()).
    private final Set<String> indexedTerms = new HashSet<>();

    public void indexDocument(String documentId, String text) {
        if (documentId == null || text == null) {
            return;
        }
        Matcher matcher = WORD_PATTERN.matcher(text);
        while (matcher.find()) {
            indexTrie.addWord(matcher.group(), documentId);
            indexedTerms.add(Trie.normalize(matcher.group()));
        }
    }

    public Set<String> search(String word) {
        if (word == null || word.isBlank()) {
            throw new com.finalproject.common.ValidationException("Search word cannot be blank");
        }
        return indexTrie.findDocumentsForWord(word.trim());
    }

    /** Indexes the title and body text of every document in the collection. */
    public void indexAll(Collection<Document> documents) {
        for (Document doc : documents) {
            indexDocument(doc.getId(), doc.getTitle());
            indexDocument(doc.getId(), doc.getText());
        }
    }

    /** Alias of {@link #search(String)}: ids of every document containing the term. */
    public Set<String> lookup(String term) {
        return search(term);
    }

    /** Number of distinct (lower-cased) terms indexed so far. */
    public int indexedTermCount() {
        return indexedTerms.size();
    }
}
