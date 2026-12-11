package com.finalproject.model;

import com.finalproject.core.EditDistance;
import com.finalproject.core.PriceParser;

import java.util.LinkedHashMap;
import java.util.Map;

public final class GroceryItem {
    private final String recordId;
    private final String productName;
    private final String retailer;
    private final String category;
    private final String searchQuery;
    private final String priceText;
    private final String location;
    private final String pageUrl;
    private final String imageUrl;
    private final PriceParser.ParsedPrice parsedPrice;

    public GroceryItem(String recordId, String productName, String retailer, String category, // Constructor for GroceryItem without imageUrl
                        String searchQuery, String priceText, String location, String pageUrl) {
        this(recordId, productName, retailer, category, searchQuery, priceText, location, pageUrl, null);
    }

  
    public GroceryItem(String recordId, String productName, String retailer, String category, // Constructor for GroceryItem with all fields, including imageUrl
                        String searchQuery, String priceText, String location, String pageUrl, String imageUrl) {
        this.recordId = recordId;
        this.productName = productName == null ? "" : productName;
        this.retailer = retailer == null ? "" : retailer;
        this.category = category == null ? "" : category;
        this.searchQuery = searchQuery == null ? "" : searchQuery;
        this.priceText = priceText == null ? "" : priceText;
        this.location = location == null ? "" : location;
        this.pageUrl = pageUrl == null ? "" : pageUrl;
        this.imageUrl = (imageUrl == null || imageUrl.isBlank()) ? "" : imageUrl;
        this.parsedPrice = PriceParser.parse(this.priceText);
    }

    public String getRecordId() { return recordId; } 
    public String getProductName() { return productName; }
    public String getRetailer() { return retailer; }
    public String getCategory() { return category; }
    public String getSearchQuery() { return searchQuery; }
    public String getPriceText() { return priceText; }
    public String getLocation() { return location; }
    public String getPageUrl() { return pageUrl; }
    public String getImageUrl() { return imageUrl; }
    public PriceParser.ParsedPrice getParsedPrice() { return parsedPrice; } 

    public boolean matches(String normalizedQueryToken) { // Checking if the grocery item matches the normalized query token in any of its fields (productName, searchQuery, category, retailer)    
        return containsToken(productName, normalizedQueryToken)
                || containsToken(searchQuery, normalizedQueryToken)
                || containsToken(category, normalizedQueryToken)
                || containsToken(retailer, normalizedQueryToken);
    }

    private static final int PLURAL_SUFFIX_SLACK = 2; // Allowing for a small slack in matching plural forms of words (e.g., "apple" vs. "apples") when checking for token containment

    private static boolean containsToken(String haystack, String token) {
        if (haystack == null || token == null || token.isEmpty()) {
            return false;
        }
        for (String word : haystack.toLowerCase().split("[^a-z0-9]+")) {
            if (word.isEmpty()) continue;
            if (word.equals(token)) return true;
            if (word.startsWith(token) && word.length() - token.length() <= PLURAL_SUFFIX_SLACK) return true;
        }
        return false;
    }

    public boolean fuzzyMatches(String normalizedQueryToken) { // Checking if the grocery item fuzzy matches the normalized query token in any of its fields (productName, searchQuery, category) with a minimum length requirement for the token
        if (normalizedQueryToken == null || normalizedQueryToken.length() < 4) {
            return false;
        }
        return fuzzyContainsToken(productName, normalizedQueryToken)
                || fuzzyContainsToken(searchQuery, normalizedQueryToken)
                || fuzzyContainsToken(category, normalizedQueryToken);
    }

    private static boolean fuzzyContainsToken(String haystack, String token) { // Checking if the haystack contains a word that is similar to the token, allowing for minor differences (edit distance of 1) and considering only words that start with the same character and have a length difference of at most 2
        if (haystack == null || haystack.isBlank()) {
            return false;
        }
        for (String word : haystack.toLowerCase().split("[^a-z0-9]+")) {
            if (word.length() < 4 || word.charAt(0) != token.charAt(0)) continue;
            if (Math.abs(word.length() - token.length()) > 2) continue; // Skip words that are too different in length
            if (EditDistance.distance(word, token) <= 1) return true; // Return true if the edit distance between the word and the token is 1 or less, indicating a fuzzy match
        }
        return false;
    }

    public Map<String, Object> toJson() { // Converting the GroceryItem object to a JSON-like map representation, including all its fields
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("recordId", recordId);
        m.put("productName", productName);
        m.put("retailer", retailer);
        m.put("category", category);
        m.put("searchQuery", searchQuery);
        m.put("priceText", priceText);
        m.put("location", location);
        m.put("pageUrl", pageUrl);
        m.put("imageUrl", imageUrl);
        return m;
    }

    public static GroceryItem fromJson(Map<String, Object> m) { // Creating a GroceryItem object from a JSON-like map representation, extracting the values for each field and handling null values by converting them to empty strings
        return new GroceryItem(
                str(m.get("recordId")),
                str(m.get("productName")),
                str(m.get("retailer")),
                str(m.get("category")),
                str(m.get("searchQuery")),
                str(m.get("priceText")),
                str(m.get("location")),
                str(m.get("pageUrl")),
                str(m.get("imageUrl"))
        );
    }

    private static String str(Object o) { // Converting an object to a string representation, returning an empty string if the object is null
        return o == null ? "" : String.valueOf(o); // Return the string representation of the object, or an empty string if the object is null
    }
}
