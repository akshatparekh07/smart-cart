// Acc project/project/src/main/java/com/finalproject/httpserver/handlers/WordCompletionHandler.java

package com.finalproject.httpserver.handlers;

import com.finalproject.core.WordCompletion; 
import com.finalproject.httpserver.HttpUtil; 
import com.sun.net.httpserver.HttpExchange; 

import java.util.LinkedHashMap; 
import java.util.Map;

// Handler for completing a prefix against a vocabulary.
public final class WordCompletionHandler {
    private final WordCompletion wordCompletion; // Storing a reference to the WordCompletion instance for use in handling requests.

    public WordCompletionHandler(WordCompletion wordCompletion) {
        this.wordCompletion = wordCompletion; // Storing the provided WordCompletion instance for use in handling requests.
    }

    public void handle(HttpExchange exchange) throws Exception {
        Map<String, String> params = HttpUtil.queryParams(exchange); 
        String prefix = HttpUtil.requireParam(params, "prefix");
        int limit = HttpUtil.optionalIntParam(params, "limit", 10, 1, 50);

        WordCompletion.Result result = wordCompletion.complete(prefix, limit); // Completing the provided prefix against the vocabulary, limited to the specified number of results to avoid overwhelming the user.

        Map<String, Object> body = new LinkedHashMap<>(); 
        body.put("prefix", result.prefix); 
        body.put("completions", result.completions);
        HttpUtil.sendJson(exchange, 200, body); 
    }
}
