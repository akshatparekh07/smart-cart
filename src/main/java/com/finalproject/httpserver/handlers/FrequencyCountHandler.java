package com.finalproject.httpserver.handlers;

import com.finalproject.core.BoyerMoore;
import com.finalproject.data.DataStore;
import com.finalproject.httpserver.HttpUtil;
import com.finalproject.httpserver.Json;
import com.finalproject.model.Document;
import com.sun.net.httpserver.HttpExchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Frequency Count feature: counts how many times a word/product actually
 * appears in text, via {@link BoyerMoore} - in an optional pasted reference
 * text (for a quick, self-contained demo of the algorithm itself), or, if
 * none is supplied, across every document currently loaded into
 * {@link DataStore} (the bundled dataset plus anything crawled). This is
 * distinct from Search Frequency ({@link SearchFrequencyHandler}), which
 * counts how many times a client has *searched* for the word, not how many
 * times it textually occurs.
 */
public final class FrequencyCountHandler {
    private final DataStore dataStore;

    public FrequencyCountHandler(DataStore dataStore) {
        this.dataStore = dataStore;
    }

    public void handle(HttpExchange exchange) throws Exception {
        Map<String, Object> request = Json.parseObject(HttpUtil.readBody(exchange));

        Object wordObj = request.get("word");
        if (!(wordObj instanceof String) || ((String) wordObj).isBlank()) {
            throw new com.finalproject.common.ValidationException("Request body must include a non-blank 'word' field");
        }
        String word = ((String) wordObj).trim();

        Object referenceTextObj = request.get("referenceText");
        String referenceText = referenceTextObj instanceof String ? (String) referenceTextObj : null;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("word", word);

        if (referenceText != null && !referenceText.isBlank()) {
            List<Integer> positions = BoyerMoore.findAllOccurrences(word, referenceText);
            body.put("mode", "referenceText");
            body.put("occurrenceCount", positions.size());
            body.put("occurrenceIndexes", positions);
            HttpUtil.sendJson(exchange, 200, body);
            return;
        }

        List<Map<String, Object>> perDocument = new ArrayList<>();
        int total = 0;
        for (Document doc : dataStore.getAllDocuments()) {
            int count = BoyerMoore.countOccurrences(word, doc.getTitle())
                    + BoyerMoore.countOccurrences(word, doc.getText());
            if (count == 0) {
                continue;
            }
            total += count;
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("documentId", doc.getId());
            entry.put("title", doc.getTitle());
            entry.put("source", doc.getSource());
            entry.put("occurrenceCount", count);
            perDocument.add(entry);
        }
        perDocument.sort((a, b) -> Integer.compare((Integer) b.get("occurrenceCount"), (Integer) a.get("occurrenceCount")));
        int limit = 20;
        List<Map<String, Object>> top = perDocument.size() > limit ? perDocument.subList(0, limit) : perDocument;

        body.put("mode", "corpus");
        body.put("totalOccurrences", total);
        body.put("documentsContainingWord", perDocument.size());
        body.put("topDocuments", top);
        HttpUtil.sendJson(exchange, 200, body);
    }
}
