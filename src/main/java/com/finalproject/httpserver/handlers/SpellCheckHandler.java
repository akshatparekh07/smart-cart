package com.finalproject.httpserver.handlers;

import com.finalproject.core.SpellChecker;
import com.finalproject.httpserver.HttpUtil;
import com.sun.net.httpserver.HttpExchange;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Spell Checking feature: given one word, says whether it's a known word
 * (an O(word length) check against the same vocabulary Trie Word Completion
 * uses) and, if not, suggests close alternatives ranked by Levenshtein edit
 * distance ({@link com.finalproject.core.EditDistance}) - exactly what the
 * assignment spec calls for ("Edit distance algorithm can be used to
 * compare the user's input with existing word from source files").
 *
 * This is the same {@link SpellChecker} engine {@link CompareHandler} uses
 * internally for its own "did you mean" fallback when a grocery search
 * returns nothing at all - exposed here as its own small, independent
 * endpoint so the Spell Checking feature can be demonstrated directly
 * (e.g. via curl/Postman), rather than only indirectly through an empty
 * Compare Groceries search.
 *
 * Deliberately NOT wired into the GUI (no form/button in index.html or
 * app.js calls this route) - the project's division-of-work documentation
 * credits Spell Checking's standalone demo as removed, owned by a
 * different teammate, so this stays API-only by design rather than
 * re-introducing a visible "Smart Spelling" tab.
 */
public final class SpellCheckHandler {
    private final SpellChecker spellChecker;

    public SpellCheckHandler(SpellChecker spellChecker) {
        this.spellChecker = spellChecker;
    }

    public void handle(HttpExchange exchange) throws Exception {
        Map<String, String> params = HttpUtil.queryParams(exchange);
        String word = HttpUtil.requireParam(params, "word");

        SpellChecker.Result result = spellChecker.check(word);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("word", word);
        body.put("correct", result.exists);
        body.put("suggestions", result.suggestions);
        HttpUtil.sendJson(exchange, 200, body);
    }
}
