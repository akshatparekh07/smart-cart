package com.finalproject.basket;

import com.finalproject.core.PriceParser;
import com.finalproject.data.GroceryCatalog;
import com.finalproject.model.GroceryItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Weekly Basket Planner (new feature, merging the two ideas "basket
 * optimizer" and "split the cart" into one engine): given a shopping list
 * of item names, answers two real questions a grocery shopper actually
 * asks:
 *
 *  1. "If I only want to visit ONE store, which one is cheapest for my
 *     whole list?" ({@link #plan}'s {@code singleStoreOptions}).
 *  2. "If I'm willing to split my trip across stores, picking each item's
 *     cheapest offer wherever it is, how much would I actually save, and
 *     where would I have to go?" ({@code splitPlan}).
 *
 * Every number here comes straight from the live/seed catalog's own
 * {@code price_text} - no invented prices, no assumed substitutions. An
 * item this engine can't find anywhere is reported as "not found" for
 * that query rather than silently dropped or guessed at, and a store that
 * doesn't carry every requested item is still shown (clearly marked with
 * its real coverage), never hidden, so the planner never implies a
 * cheaper-looking total that's secretly missing items.
 *
 * Uses each offer's raw listed price ({@link PriceParser.ParsedPrice#rawAmount}) -
 * the same number already shown to the user elsewhere as an item's price -
 * not the per-unit normalized value (which exists for comparing package
 * sizes, not for totaling a cart).
 */
public final class BasketPlanner {

    /** Only this many top single-store options are returned - a shopper doesn't need all 20 retailers ranked. */
    private static final int MAX_SINGLE_STORE_OPTIONS = 6;

    /** How many candidate offers per item/retailer combo are scanned to find each retailer's cheapest. */
    private static final int CANDIDATES_PER_ITEM = 60;

    private final GroceryCatalog catalog;

    public BasketPlanner(GroceryCatalog catalog) {
        this.catalog = catalog;
    }

    /** One requested basket line and the offer chosen for it in a particular plan (offer is null if genuinely not found). */
    public static final class ItemPick {
        public final String query;
        public final GroceryItem offer;

        ItemPick(String query, GroceryItem offer) {
            this.query = query;
            this.offer = offer;
        }
    }

    /** The basket's total cost if bought entirely at one retailer, with real coverage (some items may be missing there). */
    public static final class StoreOption {
        public final String retailer;
        public final List<ItemPick> picks;
        public final double total;
        public final int itemsFound;
        public final int itemsRequested;

        StoreOption(String retailer, List<ItemPick> picks, double total, int itemsFound, int itemsRequested) {
            this.retailer = retailer;
            this.picks = picks;
            this.total = total;
            this.itemsFound = itemsFound;
            this.itemsRequested = itemsRequested;
        }

        public boolean isFullCoverage() {
            return itemsFound == itemsRequested;
        }
    }

    /** The basket's total cost if each item is bought at whichever retailer has it cheapest - the "split the cart" plan. */
    public static final class SplitPlan {
        public final List<ItemPick> picks;
        public final double total;
        public final Map<String, Double> totalsByRetailer;
        public final int itemsFound;

        SplitPlan(List<ItemPick> picks, double total, Map<String, Double> totalsByRetailer, int itemsFound) {
            this.picks = picks;
            this.total = total;
            this.totalsByRetailer = totalsByRetailer;
            this.itemsFound = itemsFound;
        }

        public int storeCount() {
            return totalsByRetailer.size();
        }
    }

    public static final class PlanResult {
        public final int itemsRequested;
        public final List<StoreOption> singleStoreOptions; // cheapest first; full-coverage stores ranked ahead of partial ones
        public final SplitPlan splitPlan;
        /** Null, honestly, when no single store covers every item - there is then nothing real to compare the split plan's savings against. */
        public final Double savingsVsBestFullCoverageStore;

        PlanResult(int itemsRequested, List<StoreOption> singleStoreOptions, SplitPlan splitPlan, Double savings) {
            this.itemsRequested = itemsRequested;
            this.singleStoreOptions = singleStoreOptions;
            this.splitPlan = splitPlan;
            this.savingsVsBestFullCoverageStore = savings;
        }
    }

    public PlanResult plan(List<String> queries, String city) {
        List<String> cleanQueries = new ArrayList<>();
        for (String q : queries) {
            if (q != null && !q.isBlank()) cleanQueries.add(q.trim());
        }

        // query -> (retailer -> that retailer's cheapest real offer for this query)
        Map<String, Map<String, GroceryItem>> perQueryRetailerBest = new LinkedHashMap<>();
        Set<String> allRetailers = new LinkedHashSet<>();

        for (String query : cleanQueries) {
            Map<String, GroceryItem> byRetailer = new LinkedHashMap<>();
            for (GroceryItem item : catalog.search(query, CANDIDATES_PER_ITEM, city)) {
                String retailer = item.getRetailer();
                PriceParser.ParsedPrice price = item.getParsedPrice();
                if (retailer == null || retailer.isBlank() || price == null) continue;

                GroceryItem existing = byRetailer.get(retailer);
                if (existing == null || price.rawAmount < existing.getParsedPrice().rawAmount) {
                    byRetailer.put(retailer, item);
                }
            }
            perQueryRetailerBest.put(query, byRetailer);
            allRetailers.addAll(byRetailer.keySet());
        }

        List<StoreOption> options = new ArrayList<>();
        for (String retailer : allRetailers) {
            List<ItemPick> picks = new ArrayList<>();
            double total = 0;
            int found = 0;
            for (String query : cleanQueries) {
                GroceryItem offer = perQueryRetailerBest.get(query).get(retailer);
                picks.add(new ItemPick(query, offer));
                if (offer != null) {
                    found++;
                    total += offer.getParsedPrice().rawAmount;
                }
            }
            options.add(new StoreOption(retailer, picks, total, found, cleanQueries.size()));
        }
        // Full-coverage stores first; among stores that don't have everything, more real
        // items found beats a lower total - otherwise a store that only carries ONE cheap
        // item on the list would misleadingly rank above one that carries most of it, purely
        // because a smaller basket has a smaller total.
        options.sort(Comparator
                .comparing((StoreOption o) -> !o.isFullCoverage())
                .thenComparing((StoreOption o) -> -o.itemsFound)
                .thenComparing(o -> o.total));
        List<StoreOption> topOptions = options.size() > MAX_SINGLE_STORE_OPTIONS
                ? options.subList(0, MAX_SINGLE_STORE_OPTIONS)
                : options;

        List<ItemPick> splitPicks = new ArrayList<>();
        Map<String, Double> totalsByRetailer = new LinkedHashMap<>();
        double splitTotal = 0;
        int splitFound = 0;
        for (String query : cleanQueries) {
            GroceryItem best = null;
            double bestPrice = Double.MAX_VALUE;
            for (GroceryItem candidate : perQueryRetailerBest.get(query).values()) {
                double price = candidate.getParsedPrice().rawAmount;
                if (price < bestPrice) {
                    bestPrice = price;
                    best = candidate;
                }
            }
            splitPicks.add(new ItemPick(query, best));
            if (best != null) {
                splitFound++;
                splitTotal += bestPrice;
                totalsByRetailer.merge(best.getRetailer(), bestPrice, Double::sum);
            }
        }
        SplitPlan splitPlan = new SplitPlan(splitPicks, splitTotal, totalsByRetailer, splitFound);

        Double bestFullCoverageTotal = options.stream()
                .filter(StoreOption::isFullCoverage)
                .map(o -> o.total)
                .min(Double::compareTo)
                .orElse(null);
        Double savings = bestFullCoverageTotal == null ? null : (bestFullCoverageTotal - splitTotal);

        return new PlanResult(cleanQueries.size(), topOptions, splitPlan, savings);
    }
}
