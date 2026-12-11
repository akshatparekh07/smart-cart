package com.finalproject.core;

import com.finalproject.model.Document;
import com.finalproject.model.RankedPage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.ToDoubleFunction;

/**
 * Page Ranking feature: ranks documents for a search term by a weighted
 * score of (a) how many times the term actually occurs in the document's
 * title/text, via {@link BoyerMoore}, and (b) an optional external
 * "price relevance" signal supplied per-document by the caller - kept as a
 * plain {@link ToDoubleFunction} here (rather than a hard dependency on
 * {@code data.GroceryCatalog}) so this class has no dependency on the data
 * package; see {@code PageRankingHandler} for where the two signals are
 * combined. A bounded max-heap ({@link PriorityQueue}) does the ranking, as
 * called for by the assignment ("Max-heap / priority queue, weighted
 * occurrence + price relevance").
 */
public final class PageRanking {

    public static final double DEFAULT_OCCURRENCE_WEIGHT = 1.0;
    public static final double DEFAULT_PRICE_WEIGHT = 2.0;

    private final double occurrenceWeight;
    private final double priceWeight;

    public PageRanking() {
        this(DEFAULT_OCCURRENCE_WEIGHT, DEFAULT_PRICE_WEIGHT);
    }

    public PageRanking(double occurrenceWeight, double priceWeight) {
        this.occurrenceWeight = occurrenceWeight;
        this.priceWeight = priceWeight;
    }

    /**
     * @param documents     candidate documents to rank
     * @param term          the search term to look for
     * @param priceRelevance optional per-document relevance score (0.0 if null/unused)
     * @param limit         max results to return
     */
    public List<RankedPage> rank(Collection<Document> documents, String term,
                                  ToDoubleFunction<Document> priceRelevance, int limit) {
        if (term == null || term.isBlank()) {
            throw new com.finalproject.common.ValidationException("Search term cannot be blank");
        }
        String normalized = term.trim().toLowerCase();

        // Max-heap: PriorityQueue is a min-heap by default, so the comparator
        // is reversed (b, a) to pop the highest score first.
        PriorityQueue<RankedPage> maxHeap = new PriorityQueue<>((a, b) -> Double.compare(b.getScore(), a.getScore()));

        for (Document doc : documents) {
            int occurrences = BoyerMoore.countOccurrences(normalized, doc.getTitle())
                    + BoyerMoore.countOccurrences(normalized, doc.getText());
            if (occurrences == 0) {
                continue;
            }
            double relevance = priceRelevance == null ? 0.0 : priceRelevance.applyAsDouble(doc);
            double score = occurrenceWeight * occurrences + priceWeight * relevance;
            maxHeap.add(new RankedPage(doc.getId(), doc.getTitle(), doc.getSource(), occurrences, relevance, score));
        }

        List<RankedPage> results = new ArrayList<>();
        while (!maxHeap.isEmpty() && results.size() < limit) {
            results.add(maxHeap.poll());
        }
        return results;
    }
}
