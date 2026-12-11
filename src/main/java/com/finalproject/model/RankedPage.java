package com.finalproject.model;

/**
 * One ranked result from the Page Ranking feature: a document plus the
 * occurrence count and price-relevance score that produced its final
 * weighted ranking score.
 */
public final class RankedPage {
    private final String documentId;
    private final String title;
    private final String source;
    private final int occurrenceCount;
    private final double priceRelevance;
    private final double score;

    public RankedPage(String documentId, String title, String source,
                       int occurrenceCount, double priceRelevance, double score) {
        this.documentId = documentId;
        this.title = title;
        this.source = source;
        this.occurrenceCount = occurrenceCount;
        this.priceRelevance = priceRelevance;
        this.score = score;
    }

    public String getDocumentId() { return documentId; }
    public String getTitle() { return title; }
    public String getSource() { return source; }
    public int getOccurrenceCount() { return occurrenceCount; }
    public double getPriceRelevance() { return priceRelevance; }
    public double getScore() { return score; }
}
