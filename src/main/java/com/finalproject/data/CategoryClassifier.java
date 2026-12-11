package com.finalproject.data;

import com.finalproject.model.GroceryItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Assigns every {@link GroceryItem} to one of a small, fixed set of
 * display categories for the Compare Groceries "Browse" view (see {@link
 * GroceryCatalog#browse}) - grouping offers into sections like "Produce"
 * or "Dairy and eggs" the way a grocery store's own aisles would, instead
 * of requiring a search first.
 *
 * Most CSV-seeded rows already carry a real {@code category} value (see
 * the bundled dataset), which is used as-is after being mapped onto this
 * class's fixed category set. Every live-scraped offer, however, has an
 * empty category - {@code scrape/ListingScraper}'s generic, per-site-code-
 * free heuristic has no way to know a site's own category taxonomy, only
 * a product name and a price - so for those (and for any seed row with a
 * blank category) this class falls back to a simple keyword match against
 * the product name/search query. This is a best-effort classifier, not a
 * trained model: a product whose name doesn't contain any of the listed
 * keywords lands in "Other" rather than being guessed at incorrectly.
 */
public final class CategoryClassifier {

    public static final String PRODUCE = "Produce";
    public static final String DAIRY_AND_EGGS = "Dairy and eggs";
    public static final String MEAT_AND_SEAFOOD = "Meat and seafood";
    public static final String BAKERY = "Bakery";
    public static final String BEVERAGES = "Beverages";
    public static final String PANTRY_STAPLES = "Pantry staples";
    public static final String SNACKS_AND_SWEETS = "Snacks and sweets";
    public static final String OTHER = "Other";

    /** Display order for the Browse view - produce first (most commonly searched fresh items), "Other" always last. */
    public static final List<String> DISPLAY_ORDER = List.of(
            PRODUCE, DAIRY_AND_EGGS, MEAT_AND_SEAFOOD, BAKERY, BEVERAGES,
            PANTRY_STAPLES, SNACKS_AND_SWEETS, OTHER
    );

    private CategoryClassifier() {
    }

    // Keyword -> category, checked in order; first match wins. Deliberately
    // simple substring matching (same spirit as GroceryItem#matches) rather
    // than a dictionary/NLP approach - consistent with this project's "no
    // third-party library" constraint and easy to extend with one more line.
    private static final Map<String, String> KEYWORD_CATEGORY = buildKeywordMap();

    private static Map<String, String> buildKeywordMap() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String k : new String[] {
                "onion", "tomato", "potato", "carrot", "apple", "banana", "lettuce", "garlic",
                "cucumber", "pepper", "broccoli", "spinach", "grape", "orange", "berry", "lemon",
                "lime", "avocado", "mushroom", "celery", "corn", "cabbage", "squash", "zucchini",
                "eggplant", "produce", "vegetable", "veggie", "fruit"
        }) m.put(k, PRODUCE);
        for (String k : new String[] {
                "egg", "milk", "cheese", "yogurt", "yoghurt", "butter", "cream", "dairy"
        }) m.put(k, DAIRY_AND_EGGS);
        for (String k : new String[] {
                "chicken", "beef", "bacon", "pork", "turkey", "fish", "salmon", "shrimp", "sausage",
                "ham", "steak", "meat", "seafood", "tuna"
        }) m.put(k, MEAT_AND_SEAFOOD);
        for (String k : new String[] {
                "bread", "bun", "bagel", "muffin", "croissant", "roll", "bakery", "tortilla", "pita"
        }) m.put(k, BAKERY);
        for (String k : new String[] {
                "coffee", "tea", "juice", "soda", "pop", "water", "cola", "beverage", "drink"
        }) m.put(k, BEVERAGES);
        for (String k : new String[] {
                "rice", "pasta", "flour", "sugar", "oats", "oatmeal", "cereal", "sauce", "soup",
                "beans", "noodle", "spaghetti", "penne", "pantry", "spice", "oil", "vinegar"
        }) m.put(k, PANTRY_STAPLES);
        for (String k : new String[] {
                "chips", "cookie", "chocolate", "candy", "cracker", "snack", "popcorn", "pretzel",
                "granola bar", "ice cream"
        }) m.put(k, SNACKS_AND_SWEETS);
        return m;
    }

    /** The display category for this item: its own stated category if usable, otherwise a keyword guess from its name, otherwise "Other". */
    /** Category of a single word ("apples" -> Produce, "wings" -> Meat and seafood), or null if unknown. */
    public static String categoryOfWord(String word) {
        if (word == null) return null;
        String w = word.toLowerCase();
        for (String form : new String[] {w, w.endsWith("es") ? w.substring(0, w.length() - 2) : w,
                w.endsWith("s") ? w.substring(0, w.length() - 1) : w}) {
            String c = KEYWORD_CATEGORY.get(form);
            if (c != null) return c;
        }
        return null;
    }

    public static String classify(GroceryItem item) {
        String stated = normalizeStatedCategory(item.getCategory());
        if (stated != null) {
            return stated;
        }
        String haystack = (item.getProductName() + " " + item.getSearchQuery()).toLowerCase();
        List<String> words = List.of(haystack.split("[^a-z0-9]+"));

        for (Map.Entry<String, String> entry : KEYWORD_CATEGORY.entrySet()) {
            String keyword = entry.getKey();
            if (keyword.indexOf(' ') >= 0) {
                // A multi-word keyword (e.g. "ice cream") can't be matched
                // word-by-word, so it keeps the simpler substring check.
                if (haystack.contains(keyword)) {
                    return entry.getValue();
                }
                continue;
            }
            // Whole-word (or whole-word-prefix, to catch plurals like
            // "onions"/"eggs") matching only - NOT a raw substring check
            // against the whole haystack. A raw substring check was the
            // actual bug found during testing: "Compliments White Eggs"
            // was misclassified as Produce because the brand name
            // "Compliments" contains the produce keyword "lime" as a
            // substring ("comp-LIME-nts"). Matching per tokenized word
            // instead (with a prefix check, not a bare substring check,
            // to still allow "eggs".startsWith("egg")) rules that out
            // while keeping plural-form matching.
            for (String word : words) {
                if (word.equals(keyword) || word.startsWith(keyword)) {
                    return entry.getValue();
                }
            }
        }
        return OTHER;
    }

    // Extra everyday grocery words beyond the category keywords above, used only by
    // looksLikeGrocery() so live-scraped junk (gadgets, coupons, travel, contests)
    // is rejected while ordinary flyer items (brands, cuts, packaged goods) are kept.
    private static final java.util.Set<String> EXTRA_GROCERY_WORDS = java.util.Set.of(
            "romaine", "salad", "kale", "melon", "watermelon", "pear", "peach", "plum", "mango", "pineapple",
            "cauliflower", "asparagus", "beet", "radish", "ginger", "herb", "basil", "cilantro", "parsley",
            "strawberry", "blueberry", "raspberry", "cherry", "clementine", "mandarin", "kiwi", "peas",
            "mozzarella", "cheddar", "parmesan", "feta", "milk", "kefir", "margarine", "whipping",
            "wings", "drumstick", "thigh", "breast", "roast", "ribs", "fillet", "patty", "patties", "lamb",
            "veal", "burger", "hotdog", "wiener", "deli", "pepperoni", "salami", "cod", "tilapia", "crab",
            "lobster", "scallop", "bagels", "baguette", "sourdough", "donut", "doughnut", "cake", "pie",
            "beer", "wine", "kombucha", "sparkling", "lemonade", "gatorade", "pepsi", "coke", "sprite",
            "honey", "jam", "syrup", "salt", "mayo", "mayonnaise", "ketchup", "mustard", "dressing",
            "broth", "stock", "lentil", "lentils", "chickpea", "chickpeas", "nuts", "almond", "almonds",
            "peanut", "cashew", "walnut", "tofu", "hummus", "salsa", "dip", "pizza", "frozen", "fries",
            "lays", "lay's", "doritos", "pringles", "nacho", "nachos", "crisps", "mints",
            "kraft", "campbell", "campbells", "heinz", "oreo", "cheerios", "kellogg", "kellogg's",
            "grocery", "groceries", "organic", "dozen", "litre", "liter", "kg", "lb", "per kg", "per lb",
            "yoghurt", "oat", "oats", "quinoa", "couscous", "bran", "waffle", "pancake", "baking",
            "chocolates", "candies", "cookies", "crackers", "snacks", "popcorn", "gummies"
    );

    // Words that mark a listing as NOT a grocery product even if it also contains a food
    // word (e.g. "Night Cream", "Tea Kettle", "Water Jug", "Chuck E. Cheese", "Promo Codes").
    private static final java.util.Set<String> NON_GROCERY_WORDS = java.util.Set.of(
            "kettle", "jug", "bottle", "clock", "coupon", "promo", "code", "codes", "gum", "toothpaste",
            "restaurant", "feast", "chuck", "night", "body", "skin", "shampoo", "conditioner", "lotion",
            "cultivation", "shower", "generator", "subscription", "gift", "card", "points", "pet", "dog",
            "cat", "litter", "vet", "toy", "toys", "speaker", "camera", "laptop", "phone", "tv", "shoes",
            "pyjamas", "flannel", "hotel", "flight", "flights", "bookings", "booking",
            "heating", "tank", "furnace", "removal", "certified", "surging", "rebate", "rebates", "insurance",
            "mortgage", "loan", "gas", "fuel", "energy", "installation", "install", "contractor", "contractors",
            "prices", "adds", "topping", "province", "provinces", "tax", "taxes", "rent", "salary", "stocks"
    );

    // A real product name never starts mid-sentence ("and certified ...", "With winter ...").
    private static final java.util.Set<String> SENTENCE_STARTERS = java.util.Set.of(
            "and", "with", "or", "the", "for", "to", "at", "in", "on", "but", "is", "are", "from", "by", "of", "as", "if", "when", "that"
    );

    // No real grocery line item costs this much; anything above is a gadget, service or fee.
    private static final double MAX_GROCERY_PRICE = 150.0;

    /**
     * Strict "is this a grocery product?" test for live-scraped items. Stricter than
     * {@link #classify}: it only accepts WHOLE words (or simple plurals), never word
     * prefixes, because prefix matching lets junk through ("limited" starts with "lime",
     * "team" with "tea", "popular" with "pop", "rollback" with "roll"). Items whose
     * stated category is a real grocery bucket also pass.
     */
    public static boolean looksLikeGrocery(GroceryItem item) {
        if (item == null) return false;
        String name = item.getProductName() == null ? "" : item.getProductName().trim();
        if (name.isEmpty()) return false;
        String firstWord = name.split("[^A-Za-z']+")[0].toLowerCase();
        if (SENTENCE_STARTERS.contains(firstWord)) return false;
        com.finalproject.core.PriceParser.ParsedPrice price = item.getParsedPrice();
        if (price != null && price.rawAmount > MAX_GROCERY_PRICE) return false;
        if (normalizeStatedCategory(item.getCategory()) != null) return true;
        String haystack = ((item.getProductName() == null ? "" : item.getProductName()) + " "
                + (item.getSearchQuery() == null ? "" : item.getSearchQuery())).toLowerCase();
        for (String word : haystack.split("[^a-z0-9']+")) {
            if (word.length() < 2) continue;
            if (isNonGroceryWord(word)) return false;
        }
        for (String word : haystack.split("[^a-z0-9']+")) {
            if (word.length() < 2) continue;
            if (isGroceryWord(word)) return true;
        }
        return false;
    }

    private static boolean isNonGroceryWord(String word) {
        return NON_GROCERY_WORDS.contains(word)
                || (word.endsWith("s") && NON_GROCERY_WORDS.contains(word.substring(0, word.length() - 1)));
    }

    private static boolean isGroceryWord(String word) {
        String[] forms = { word, word.endsWith("es") ? word.substring(0, word.length() - 2) : null,
                word.endsWith("s") ? word.substring(0, word.length() - 1) : null };
        for (String form : forms) {
            if (form != null && (KEYWORD_CATEGORY.containsKey(form) || EXTRA_GROCERY_WORDS.contains(form))) {
                return true;
            }
        }
        return false;
    }

    /** Maps a CSV-provided category string onto this class's fixed set, or null if it's blank/unrecognized (so the keyword fallback gets a turn). */
    private static String normalizeStatedCategory(String stated) {
        if (stated == null || stated.isBlank()) {
            return null;
        }
        String s = stated.trim().toLowerCase();
        if (s.contains("dairy") || s.contains("egg")) return DAIRY_AND_EGGS;
        if (s.contains("meat") || s.contains("seafood")) return MEAT_AND_SEAFOOD;
        if (s.contains("bakery") || s.contains("bread")) return BAKERY;
        if (s.contains("beverage")) return BEVERAGES;
        if (s.contains("pantry") || s.contains("staple")) return PANTRY_STAPLES;
        if (s.contains("snack") || s.contains("sweet")) return SNACKS_AND_SWEETS;
        if (s.contains("produce") || s.contains("fruit") || s.contains("vegetable")) return PRODUCE;
        return null; // a stated category this project doesn't have a bucket for yet - let the keyword fallback try
    }
}
