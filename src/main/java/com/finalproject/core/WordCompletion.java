// Acc project/project/src/main/java/com/finalproject/core/WordCompletion.java

package com.finalproject.core;

import com.finalproject.core.trie.Trie; 

import java.util.List; 


public class WordCompletion {
    
    private final Trie vocabularyTrie;
    private final int defaultLimit; 

    public WordCompletion(Trie vocabularyTrie) {
        this(vocabularyTrie, 10); // Defaulting to a limit of ten completions if none is specified.
    }

    public WordCompletion(Trie vocabularyTrie, int defaultLimit) {
        this.vocabularyTrie = vocabularyTrie; 
        this.defaultLimit = defaultLimit; 
    }

    public static final class Result {
        public final String prefix; 
        public final List<String> completions; 

        Result(String prefix, List<String> completions) {
            this.prefix = prefix; 
            this.completions = completions; 
        }
    }

    public Result complete(String prefix) {
        return complete(prefix, defaultLimit); // Using the default limit for the number of completions to return for a given prefix.
    }

    public Result complete(String prefix, int limit) {
        if (prefix == null || prefix.isBlank()) {
            throw new com.finalproject.common.ValidationException("Prefix to complete cannot be blank"); // Throwing a validation exception if the provided prefix is null or blank, indicating that the request is invalid.
        }
        String normalized = Trie.normalize(prefix.trim()); 
        List<String> completions = vocabularyTrie.wordsWithPrefix(normalized, limit); 
        return new Result(normalized, completions);
    }
}
