package com.finalproject.data;

import com.finalproject.core.PriceParser;
import com.finalproject.model.GroceryItem;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class GroceryCatalog { 

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer"); // Using a specific logger name for the project
    private volatile List<GroceryItem> seedItems = List.of(); 
    private volatile List<GroceryItem> liveItems = List.of();
    private final List<GroceryItem> manualItems = new CopyOnWriteArrayList<>();

    
    public void seedFromCsv(Path csvPath) { // Loading seed items from a CSV file
        try {
            List<List<String>> rows = CsvLoader.readRows(csvPath);
            if (rows.isEmpty()) {
                return;
            }
            List<String> header = rows.get(0);
            int idCol = CsvLoader.indexOfHeader(header, "record_id");
            int nameCol = CsvLoader.indexOfHeader(header, "product_name");
            int retailerCol = CsvLoader.indexOfHeader(header, "retailer");
            int categoryCol = CsvLoader.indexOfHeader(header, "category");
            int queryCol = CsvLoader.indexOfHeader(header, "search_query");
            int priceCol = CsvLoader.indexOfHeader(header, "price_text");
            int locationCol = CsvLoader.indexOfHeader(header, "location");
            int urlCol = CsvLoader.indexOfHeader(header, "page_url");

            List<GroceryItem> loaded = new ArrayList<>(); // Temporary list to hold loaded items
            for (int r = 1; r < rows.size(); r++) {
                List<String> row = rows.get(r);
                String name = CsvLoader.cellAt(row, nameCol); 
                if (name.isBlank()) {
                    continue; 
                }
                loaded.add(withOwnLink(new GroceryItem( // Creating a new GroceryItem with data from the CSV row
                        CsvLoader.cellAt(row, idCol).isBlank() ? ("row-" + r) : CsvLoader.cellAt(row, idCol), 
                        name,
                        CsvLoader.cellAt(row, retailerCol),
                        CsvLoader.cellAt(row, categoryCol),
                        CsvLoader.cellAt(row, queryCol),
                        CsvLoader.cellAt(row, priceCol),
                        CsvLoader.cellAt(row, locationCol),
                        CsvLoader.cellAt(row, urlCol)
                )));
            }
            seedItems = List.copyOf(loaded); // Updating the seedItems list with the newly loaded items
            LOGGER.info(() -> "Seeded " + loaded.size() + " grocery offers from " + csvPath
                    + " (blended with live/manual offers at equal priority)"); 
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not seed grocery catalog from " + csvPath
                    + " - Compare Groceries will only see live-scraped or manually added offers "
                    + "until a scrape completes.", e); // Logging a warning if there was an issue loading the CSV
        }
    }

    /**
     * Scraped "images" are almost always logos, banners, flyer screenshots or unrelated
     * page art rather than product photos, so by default no scraped image is shown and
     * the card falls back to the category emoji like every other card. Set to true to
     * show scraped images again.
     */
    public static final boolean SHOW_SCRAPED_IMAGES = false;

    private static GroceryItem withoutImage(GroceryItem i) {
        if (i.getImageUrl() == null || i.getImageUrl().isEmpty()) return i;
        return new GroceryItem(i.getRecordId(), i.getProductName(), i.getRetailer(), i.getCategory(),
                i.getSearchQuery(), i.getPriceText(), i.getLocation(), i.getPageUrl(), "");
    }

    /**
     * A scraped item's link is the search-results page it was found on, so a fish item found while
     * scraping "bread" would open Grcry's bread search. Re-point the q= part at the item's own name
     * so "View Listing" opens a search for that product.
     */
    static String retargetSearchLink(GroceryItem i) {
        String url = i.getPageUrl();
        String name = i.getProductName();
        if (url == null || name == null || !url.matches(".*[?&]q=[^&]*.*")) return url;
        String head = name.split(",")[0].replaceAll("[^A-Za-z0-9' ]", " ").trim();
        StringBuilder q = new StringBuilder();
        int n = 0;
        for (String w : head.split("\\s+")) {
            if (w.isEmpty() || w.matches("\\d+")) continue;
            if (n++ == 6) break;
            q.append(n > 1 ? " " : "").append(w);
        }
        if (q.length() == 0) return url;
        String enc;
        try {
            enc = java.net.URLEncoder.encode(q.toString(), "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return url;
        }
        return url.replaceFirst("([?&]q=)[^&]*", "$1" + java.util.regex.Matcher.quoteReplacement(enc));
    }

    private static GroceryItem withOwnLink(GroceryItem i) {
        String link = retargetSearchLink(i);
        if (link == null || link.equals(i.getPageUrl())) return i;
        return new GroceryItem(i.getRecordId(), i.getProductName(), i.getRetailer(), i.getCategory(),
                i.getSearchQuery(), i.getPriceText(), i.getLocation(), link, i.getImageUrl());
    }

    public void replaceLiveItems(List<GroceryItem> newItems) { // Replacing the current live items with a new list of items
        if (newItems == null) {
            this.liveItems = List.of();
            return;
        }
        // Grocery-only: also cleans up older saved scrapes that were restored from disk.
        List<GroceryItem> groceriesOnly = new ArrayList<>(newItems.size());
        for (GroceryItem item : newItems) {
            if (CategoryClassifier.looksLikeGrocery(item)) {
                GroceryItem cleaned = withOwnLink(item);
                groceriesOnly.add(SHOW_SCRAPED_IMAGES ? cleaned : withoutImage(cleaned));
            }
        }
        this.liveItems = List.copyOf(groceriesOnly);
    }

    public void addItem(GroceryItem item) {
        if (item != null) {
            manualItems.add(item);
        }
    }

    public int size() {
        return seedItems.size() + liveItems.size() + manualItems.size();
    }

    public int seedItemCount() {
        return seedItems.size();
    }

    public int liveItemCount() {
        return liveItems.size();
    }

    public int manualItemCount() {
        return manualItems.size();
    }

    
    private List<GroceryItem> allItemsSnapshot() { // Creating a snapshot of all items from seed, live, and manual lists
        List<GroceryItem> all = new ArrayList<>(seedItems.size() + liveItems.size() + manualItems.size());
        all.addAll(liveItems);
        all.addAll(manualItems);
        all.addAll(seedItems);
        return all;
    }

    
    public GroceryItem findByRecordId(String recordId) { // Searching for a GroceryItem by its record ID
        if (recordId == null || recordId.isBlank()) return null;// Return null if the record ID is null or blank
        for (GroceryItem item : allItemsSnapshot()) {
            if (recordId.equals(item.getRecordId())) {// Check if the current item's record ID matches the provided record ID
                return item; // Return the matching GroceryItem if found
            }
        }
        return null;
    }

   
    public java.util.Map<String, GroceryItem> findByRecordIds(java.util.Collection<String> recordIds) { // Searching for multiple GroceryItems by their record IDs
        java.util.Map<String, GroceryItem> result = new java.util.LinkedHashMap<>();
        if (recordIds == null || recordIds.isEmpty()) return result;
        java.util.Set<String> wanted = new java.util.HashSet<>(recordIds); 
        for (GroceryItem item : allItemsSnapshot()) {
            String id = item.getRecordId();
            if (id != null && wanted.contains(id) && !result.containsKey(id)) { 
                result.put(id, item);
                if (result.size() == wanted.size()) break;
            }
        }
        return result;
    }

   
    // Words that turn an item into a DIFFERENT product from the one searched for
    // ("chocolate milk", "coffee creamer", "bread crumbs", "milk-bone dog treats").
    // They only disqualify an item when the shopper did not type that word themselves.
    private static final java.util.Set<String> DERIVED_WORDS = java.util.Set.of(
            "crumb", "crumbs", "stick", "sticks", "pudding", "dough", "chocolate", "coconut", "condensed",
            "evaporated", "almond", "soy", "oat", "powder", "powdered", "shake", "creamer", "whitener", "mug", "filter",
            "maker", "machine", "cake", "cakes", "cookie", "cookies", "ice", "soup", "rings", "dip", "dressing",
            "flavoured", "flavored", "pizza", "sandwich", "sandwiches", "cereal", "bar", "bars", "juice", "sauce",
            "jam", "spread", "rusk", "rusks", "enhancer", "enhancers", "foam", "body", "firming", "nivea", "quail", "duck", "peanut", "nut", "nuts", "skin", "toner", "serum", "scramble", "carbonara", "teriyaki", "fried", "bbq", "frozen", "meal", "meals", "dish", "side", "creamy", "wrapped", "medallions", "serveware", "tea", "lattes", "latte", "mushroom", "mac", "wedges", "steak", "szechuan", "savoury", "savory", "sidekicks", "seasoning", "mix", "chips", "snack", "snacks", "dog", "cat", "pet", "treats", "treat",
            "bone", "kibble", "shampoo", "soap", "lotion", "candle", "toy", "toys", "gum", "vitamin", "supplement"
    );

    /**
     * True when this item is genuinely the product the shopper searched for: every typed
     * word appears as a whole word (or simple plural) in the product NAME - not just as a
     * prefix of another word ("bread" must not match "breaded" or "breadsticks"), not just
     * in the search-query/category/retailer columns - and the name has no word marking it
     * as a different product (see DERIVED_WORDS).
     */
    static boolean isLikeForLike(GroceryItem item, String[] queryTokens) {
        String name = item.getProductName();
        if (name == null || name.isBlank()) return false;
        java.util.Set<String> words = new java.util.HashSet<>(java.util.Arrays.asList(name.toLowerCase().split("[^a-z0-9]+")));
        java.util.Set<String> typed = new java.util.HashSet<>();
        for (String t : queryTokens) {
            if (t.isEmpty()) continue;
            typed.add(t);
            if (!words.contains(t) && !words.contains(t + "s") && !words.contains(t + "es")) return false;
        }
        // A different kind of food in the name ("Prince Apples ... Chicken Wings" searched as "apples")
        // means it is not the product searched for.
        java.util.Set<String> queryCategories = new java.util.HashSet<>();
        for (String t : queryTokens) {
            String c = CategoryClassifier.categoryOfWord(t);
            if (c != null) queryCategories.add(c);
        }
        if (!queryCategories.isEmpty()) {
            for (String w : words) {
                String c = CategoryClassifier.categoryOfWord(w);
                if (c != null && !queryCategories.contains(c)) return false;
            }
        }
        // Combined dishes ("chicken with wedges and mac & cheese") are not the plain product.
        String lower = " " + name.toLowerCase() + " ";
        if (lower.contains(" with ") || lower.contains("&") || lower.contains(" and ") || lower.contains(" on ")) {
            boolean typedConnector = false;
            for (String t : queryTokens) if (t.equals("and") || t.equals("with")) typedConnector = true;
            if (!typedConnector) return false;
        }
        for (String w : words) {
            if (DERIVED_WORDS.contains(w) && !typed.contains(w) && !typed.contains(w + "s")
                    && !(w.endsWith("s") && typed.contains(w.substring(0, w.length() - 1)))) {
                return false;
            }
        }
        return true;
    }

    public List<GroceryItem> search(String query, int limit) { // Searching for GroceryItems based on a query string and a limit on the number of results
        return search(query, limit, null);
    }

   
    public List<GroceryItem> search(String query, int limit, String city) { // Searching for GroceryItems based on a query string, a limit on the number of results, and an optional city filter
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String[] tokens = query.toLowerCase().trim().split("\\s+"); // Splitting the query into individual tokens for matching

        
        List<GroceryItem> liveSnapshot = liveItems; // Creating a snapshot of the live items for matching
        List<GroceryItem> seedSnapshot = seedItems; // Creating a snapshot of the seed items for matching
        List<GroceryItem> matched = new ArrayList<>();
        java.util.Map<GroceryItem, Integer> sourcePriority = new java.util.IdentityHashMap<>(); // Using an IdentityHashMap to track the priority of matched items based on their source (live, manual, seed)
        matchInto(matched, sourcePriority, liveSnapshot, tokens, 0); 
        matchInto(matched, sourcePriority, manualItems, tokens, 0);
        matchInto(matched, sourcePriority, seedSnapshot, tokens, 0);

        fuzzyMatchInto(matched, sourcePriority, liveSnapshot, tokens); 
        fuzzyMatchInto(matched, sourcePriority, manualItems, tokens);
        fuzzyMatchInto(matched, sourcePriority, seedSnapshot, tokens);

        // Like-for-like only: when real matches exist, drop look-alikes (breadsticks / breaded squid for
        // "bread", chocolate milk for "milk"). With no real match (e.g. a typo) the fuzzy results stay.
        List<GroceryItem> likeForLike = new ArrayList<>();
        for (GroceryItem item : matched) {
            if (isLikeForLike(item, tokens)) likeForLike.add(item);
        }
        if (!likeForLike.isEmpty()) {
            matched = likeForLike;
        }

        if (city != null && !city.isBlank()) {
            matched.removeIf(i -> !locationMatches(i.getLocation(), city)); // Filtering matched items based on the specified city, if provided
        }

        java.util.Map<String, Long> categoryFrequency = matched.stream()
                .map(i -> i.getParsedPrice())
                .filter(p -> p != null && p.normalizedValue != null)
                .collect(java.util.stream.Collectors.groupingBy(p -> p.comparisonCategory, java.util.stream.Collectors.counting())); // Counting the frequency of each category among the matched items for ranking purposes

        matched.sort(Comparator
                .comparing((GroceryItem i) -> sourcePriority.getOrDefault(i, 1)) 
                .thenComparing(this::rankTier)
                .thenComparing((GroceryItem i) -> categoryRank(i, categoryFrequency))
                .thenComparing(this::normalizedOrRawValue, Comparator.nullsLast(Comparator.naturalOrder())));

        return matched.size() > limit ? matched.subList(0, limit) : matched; // Returning the matched items, limited to the specified number of results
    }

    public static final class CategorySection { // Represents a section of grocery items belonging to a specific category
        public final String name;
        public final List<GroceryItem> items;

        CategorySection(String name, List<GroceryItem> items) {
            this.name = name;
            this.items = items;
        }
    }

    public static final class DealEntry { // Represents a deal entry with a grocery item, category, and value ratio
        public final GroceryItem item;
        public final String category;
        public final Double valueRatio; 

        DealEntry(GroceryItem item, String category, Double valueRatio) {
            this.item = item;
            this.category = category;
            this.valueRatio = valueRatio;
        }
    }

    public static final class BrowseResult { // Represents the result of a browse operation
        public final List<CategorySection> categories;
        public final List<DealEntry> bestDeals;

        BrowseResult(List<CategorySection> categories, List<DealEntry> bestDeals) {
            this.categories = categories;
            this.bestDeals = bestDeals;
        }
    }

   
    public BrowseResult browse(int perCategoryLimit, int bestDealsLimit) { // Browsing the grocery catalog with specified limits for per-category items and best deals
        return browse(perCategoryLimit, bestDealsLimit, null);
    }

   
    public BrowseResult browse(int perCategoryLimit, int bestDealsLimit, String city) { // Browsing the grocery catalog with specified limits for per-category items, best deals, and an optional city filter
        List<GroceryItem> all = new ArrayList<>(seedItems.size() + liveItems.size() + manualItems.size());
        all.addAll(liveItems);
        all.addAll(manualItems);
        all.addAll(seedItems);
        if (city != null && !city.isBlank()) { // Filtering all items based on the specified city, if provided
            all.removeIf(i -> !locationMatches(i.getLocation(), city));
        }

        java.util.Map<String, List<GroceryItem>> byCategory = new java.util.LinkedHashMap<>(); // Creating a map to group grocery items by their categories
        for (String name : CategoryClassifier.DISPLAY_ORDER) {
            byCategory.put(name, new ArrayList<>());
        }
        for (GroceryItem item : all) {
            byCategory.get(CategoryClassifier.classify(item)).add(item); // Classifying each grocery item and adding it to the corresponding category list
        }

        List<CategorySection> sections = new ArrayList<>(); // Creating a list to hold the category sections for the browse result
        List<DealEntry> dealCandidates = new ArrayList<>();
        int perCategoryDealCap = Math.max(1, bestDealsLimit / 3);

        for (String name : CategoryClassifier.DISPLAY_ORDER) { // Iterating through the predefined display order of categories to create sections and identify deal candidates
            List<GroceryItem> items = byCategory.get(name);
            if (items.isEmpty()) continue;
            boolean eligibleForDeals = !CategoryClassifier.OTHER.equals(name); // never rank "Other" items as best deals

            List<GroceryItem> sorted = sortedByDeal(items);
            sections.add(new CategorySection(name,
                    sorted.size() > perCategoryLimit ? sorted.subList(0, perCategoryLimit) : sorted)); // Adding the sorted items for the current category to the sections list, limited to the specified per-category limit

            double categoryAverage = sorted.stream()
                    .map(this::normalizedOrRawValue)
                    .filter(v -> v != null && v > 0)
                    .mapToDouble(Double::doubleValue)
                    .average()
                    .orElse(0); // Calculating the average value of the items in the current category for deal evaluation
            if (categoryAverage <= 0 || !eligibleForDeals) continue; // Skipping the current category if the average value is not positive

            int taken = 0; // Keeping track of the number of deal candidates taken for the current category
            for (GroceryItem item : sorted) { // Iterating through the sorted items in the current category to identify deal candidates based on their value ratio compared to the category average
                if (taken >= perCategoryDealCap) break;
                Double value = normalizedOrRawValue(item);
                if (value == null || value <= 0) continue;
                dealCandidates.add(new DealEntry(item, name, value / categoryAverage));
                taken++;
            }
        }

        List<DealEntry> bestDeals = dealCandidates.stream()
                .sorted(Comparator.comparing(d -> d.valueRatio)) // Sorting the deal candidates based on their value ratio in ascending order to identify the best deals
                .collect(java.util.stream.Collectors.toList());
        if (bestDeals.size() > bestDealsLimit) {
            bestDeals = bestDeals.subList(0, bestDealsLimit);
        }

        return new BrowseResult(sections, bestDeals); // Returning the browse result containing the category sections and the best deals identified
    }

    private List<GroceryItem> sortedByDeal(List<GroceryItem> items) { // Sorting the provided list of grocery items based on their deal ranking, category frequency, and normalized/raw value
        java.util.Map<String, Long> categoryFrequency = items.stream()
                .map(GroceryItem::getParsedPrice)
                .filter(p -> p != null && p.normalizedValue != null)
                .collect(java.util.stream.Collectors.groupingBy(p -> p.comparisonCategory, java.util.stream.Collectors.counting()));

        List<GroceryItem> sorted = new ArrayList<>(items); // Creating a copy of the provided list to sort without modifying the original list
        sorted.sort(Comparator
                .comparing(this::rankTier)
                .thenComparing((GroceryItem i) -> categoryRank(i, categoryFrequency))
                .thenComparing(this::normalizedOrRawValue, Comparator.nullsLast(Comparator.naturalOrder())));
        return sorted; // Returning the sorted list of grocery items based on the specified criteria
    }

    private void matchInto(List<GroceryItem> matched, java.util.Map<GroceryItem, Integer> sourcePriority, // Matching grocery items from the provided source list into the matched list based on the specified tokens and priority
                            List<GroceryItem> source, String[] tokens, int priority) {
        for (GroceryItem item : source) {
            for (String token : tokens) {
                if (item.matches(token)) {
                    matched.add(item);
                    sourcePriority.put(item, priority);
                    break;
                }
            }
        }
    }

    private void fuzzyMatchInto(List<GroceryItem> matched, java.util.Map<GroceryItem, Integer> sourcePriority, // Performing fuzzy matching of grocery items from the provided source list into the matched list based on the specified tokens and priority
                                 List<GroceryItem> source, String[] tokens) {
        for (GroceryItem item : source) {
            if (sourcePriority.containsKey(item)) continue; 
            for (String token : tokens) {
                if (item.fuzzyMatches(token)) {
                    matched.add(item);
                    sourcePriority.put(item, 1);
                    break;
                }
            }
        }
    }

    public java.util.Set<String> distinctRetailers() { // Retrieving a set of distinct retailers from the seed, live, and manual grocery items
        java.util.Set<String> retailers = new java.util.LinkedHashSet<>();
        for (List<GroceryItem> source : List.of(seedItems, liveItems, manualItems)) {
            for (GroceryItem item : source) {
                if (item.getRetailer() != null && !item.getRetailer().isBlank()) {
                    retailers.add(item.getRetailer().trim());
                }
            }
        }
        return retailers;
    }

    private int rankTier(GroceryItem item) { // Ranking the grocery item based on the availability and normalization of its price information
        PriceParser.ParsedPrice p = item.getParsedPrice();
        if (p == null) return 2;                      
        if (p.normalizedValue == null) return 1;        
        return 0;                                       
    }


    private int categoryRank(GroceryItem item, java.util.Map<String, Long> categoryFrequency) { // Ranking the grocery item based on the frequency of its category among the matched items, with less frequent categories ranked higher
        PriceParser.ParsedPrice p = item.getParsedPrice();
        if (p == null || p.normalizedValue == null) return Integer.MAX_VALUE;
        long frequency = categoryFrequency.getOrDefault(p.comparisonCategory, 0L);
        return (int) -frequency; 
    }

    
    private static boolean locationMatches(String location, String city) { // Checking if the provided location matches the specified city, ignoring case and whitespace
        if (location == null || location.isBlank()) return true;
        return location.toLowerCase().contains(city.trim().toLowerCase());
    }

    private Double normalizedOrRawValue(GroceryItem item) { // Retrieving the normalized value of the grocery item's price if available, otherwise returning the raw amount
        PriceParser.ParsedPrice p = item.getParsedPrice();
        if (p == null) return null;
        return p.normalizedValue != null ? p.normalizedValue : p.rawAmount;
    }

    public static final class SavingsSpotlight { // Representing a spotlight on savings for a specific query, including the cheapest and priciest grocery items and the percentage spread between them
        public final String query;
        public final GroceryItem cheapest;
        public final GroceryItem priciest;
        public final double spreadPercent;

        SavingsSpotlight(String query, GroceryItem cheapest, GroceryItem priciest, double spreadPercent) { // Initializing the SavingsSpotlight with the provided query, cheapest item, priciest item, and spread percentage
            this.query = query;
            this.cheapest = cheapest;
            this.priciest = priciest;
            this.spreadPercent = spreadPercent;
        }
    }

    public static final class RetailerStanding { // Representing the standing of a retailer based on how many times it offered the cheapest price for a specific query
        public final String retailer;
        public final int timesCheapest;

        RetailerStanding(String retailer, int timesCheapest) {
            this.retailer = retailer;
            this.timesCheapest = timesCheapest;
        }
    }

    public static final class SavingsResult { // Representing the result of a savings computation, including the number of terms analyzed, total offers, total retailers, spotlights on savings, and a leaderboard of retailers
        public final int termsAnalyzed;
        public final int totalOffers;
        public final int totalRetailers;
        public final List<SavingsSpotlight> spotlights;
        public final List<RetailerStanding> leaderboard;

        SavingsResult(int termsAnalyzed, int totalOffers, int totalRetailers,
                      List<SavingsSpotlight> spotlights, List<RetailerStanding> leaderboard) {
            this.termsAnalyzed = termsAnalyzed;
            this.totalOffers = totalOffers;
            this.totalRetailers = totalRetailers;
            this.spotlights = spotlights;
            this.leaderboard = leaderboard;
        }
    }

    private static boolean productNameMentionsWord(String productName, String query) { // Checking if the product name mentions the specified query word, considering singular and plural forms
        if (productName == null || productName.isBlank()) return false;
        String q = query.toLowerCase();
        String[] words = productName.toLowerCase().split("[^a-z0-9]+");
        int leadingWords = Math.min(words.length, 3);
        for (int i = 0; i < leadingWords; i++) {
            String word = words[i];
            if (word.equals(q) || word.equals(q + "s") || word.equals(q + "es")) return true;
        }
        return false;
    }

    public SavingsResult computeSavings(List<String> queries, int limit) { // Computing savings based on the provided list of queries and a limit on the number of spotlights to return
        List<SavingsSpotlight> spotlights = new ArrayList<>();
        java.util.Map<String, Integer> retailerWins = new java.util.LinkedHashMap<>();

        for (String query : queries) {
            List<GroceryItem> matches = search(query, 50); // Searching for grocery items that match the current query, limited to 50 results

            java.util.Map<String, List<GroceryItem>> byUnit = new java.util.LinkedHashMap<>();
            for (GroceryItem item : matches) {
                PriceParser.ParsedPrice p = item.getParsedPrice();
                if (p == null || p.normalizedValue == null) continue;
                byUnit.computeIfAbsent(p.comparisonCategory, k -> new ArrayList<>()).add(item);
            }

            // Weight and volume prices ($/g, $/mL) compare real quantities; "each" prices don't
            // (a bunch vs a 10 lb bag), so only fall back to "each" if nothing better exists.
            List<GroceryItem> comparable = null;
            for (String preferred : new String[] {"weight-g", "volume-ml"}) {
                List<GroceryItem> g = byUnit.get(preferred);
                if (g != null && g.size() >= 2 && (comparable == null || g.size() > comparable.size())) comparable = g;
            }
            if (comparable == null) {
                for (List<GroceryItem> group : byUnit.values()) {
                    if (comparable == null || group.size() > comparable.size()) comparable = group;
                }
            }
            if (comparable == null || comparable.size() < 2) continue; // Skipping the current query if there are not enough comparable items to compute savings

            GroceryItem cheapest = comparable.get(0); // Initializing the cheapest item to the first item in the comparable list
            GroceryItem priciest = comparable.get(0); // Initializing the priciest item to the first item in the comparable list
            for (GroceryItem item : comparable) {
                if (item.getParsedPrice().normalizedValue < cheapest.getParsedPrice().normalizedValue) cheapest = item;
                if (item.getParsedPrice().normalizedValue > priciest.getParsedPrice().normalizedValue) priciest = item;
            }

            double cheapVal = cheapest.getParsedPrice().normalizedValue;
            double priceyVal = priciest.getParsedPrice().normalizedValue;
            if (priceyVal <= 0 || cheapVal >= priceyVal) continue; // Skipping the current query if the priciest value is not positive or if the cheapest value is not less than the priciest value

            double spreadPercent = (1 - (cheapVal / priceyVal)) * 100; // Calculating the percentage spread between the cheapest and priciest values for the current query
            spotlights.add(new SavingsSpotlight(query, cheapest, priciest, spreadPercent));
            retailerWins.merge(cheapest.getRetailer(), 1, Integer::sum); // Incrementing the count of times the retailer of the cheapest item has won for the current query
        }

        spotlights.sort(Comparator.comparingDouble((SavingsSpotlight s) -> s.spreadPercent).reversed()); // Sorting the spotlights in descending order based on the spread percentage to highlight the most significant savings opportunities
        List<SavingsSpotlight> topSpotlights = spotlights.size() > limit ? spotlights.subList(0, limit) : spotlights;

        List<RetailerStanding> leaderboard = new ArrayList<>(); // Creating a list to hold the retailer standings for the leaderboard based on the number of times each retailer offered the cheapest price for the queries analyzed
        for (java.util.Map.Entry<String, Integer> entry : retailerWins.entrySet()) {
            leaderboard.add(new RetailerStanding(entry.getKey(), entry.getValue())); // Adding a new RetailerStanding to the leaderboard for each retailer that won at least once
        }
        leaderboard.sort(Comparator.comparingInt((RetailerStanding r) -> r.timesCheapest).reversed()); // Sorting the leaderboard in descending order based on the number of times each retailer offered the cheapest price

        return new SavingsResult(queries.size(), size(), distinctRetailers().size(), topSpotlights, leaderboard); // Returning the computed savings result, including the number of terms analyzed, total offers, total retailers, top spotlights, and the leaderboard of retailers
    }
}
