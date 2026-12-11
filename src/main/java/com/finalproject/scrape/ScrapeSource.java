package com.finalproject.scrape;

/**
 * Public grocery-deal data sources scraped every Thursday (plus on manual
 * trigger). The first five (GRCRY through GROCERYSAVER) are the sources
 * actually named in the Group 11 proposal - official retailer sites
 * (Walmart, No Frills, Metro, ...) are deliberately excluded, per the
 * proposal's own scope notes: they return access-denied / Cloudflare /
 * location-gated responses to automated requests, which would require
 * bypassing access controls and is out of scope for this project.
 *
 * SALEWHALE, FLIPP, and the 16 entries below them (REDFLAGDEALS through
 * GROCERYTRACKER) are additional real, public Canadian grocery-deal/coupon/
 * flyer sites added beyond the original proposal, at the student's
 * explicit, repeated request to widen coverage as far as can reasonably be
 * done without fabricating sources. Every one of them was verified before
 * being added here (most via web search; GROCERYTRACKER via a teammate's
 * own separately-submitted "SmartCart Part 2" project, whose crawler
 * (`SiteRules.java`) scrapes it as a real working data source) - each is a
 * real, currently-operating Canadian (or Canada-serving) site with a
 * grocery/flyer deals section, not a guess or a placeholder. They're
 * scraped with the exact same generic, no-per-site-parser heuristic as the
 * others ({@link ListingScraper}), so adding them required no
 * special-casing - and if any one's page structure doesn't suit that
 * heuristic (e.g. a JS-rendered page our plain-HTTP crawler can't execute,
 * or a bot-detection wall), that source simply reports 0 items / a failed
 * {@code SourceResult} for that run instead of breaking anything else, the
 * same resilient behaviour every source already had.
 *
 * There is no literal "every website on the web" source - that is not a
 * real, enumerable list, and scraping sites with no grocery-deal content
 * would add nothing but noise and failed requests. This enum instead keeps
 * growing with every real, verifiable Canadian grocery/flyer source found,
 * each one individually checked rather than assumed.
 */
public enum ScrapeSource {
    GRCRY("grcry", "Grcry", "https://grcry.ca/"),
    ISTHATADEAL("isthatadeal", "IsThatADeal", "https://www.isthatadeal.ca/"),
    FLYERS111("111flyers", "111Flyers", "https://www.111flyers.ca/"),
    GROCERYSAVER("grocerysaver", "GrocerySaver", "https://www.grocerysaver.ca/"),
    SALEWHALE("salewhale", "SaleWhale", "https://www.salewhale.ca/"),
    FLIPP("flipp", "Flipp", "https://flipp.com/"),
    SMARTCANUCKS("smartcanucks", "SmartCanucks", "https://smartcanucks.ca/"),
    HUNDREDGRAMS("100grams", "100grams.ca", "https://www.100grams.ca/"),
    SAVEDOTCA("save", "Save.ca", "https://save.ca/"),
    WEBSAVER("websaver", "Websaver", "https://www.websaver.ca/"),
    SOSCUISINE("soscuisine", "SOSCuisine", "https://www.soscuisine.com/"),
    REEBEE("reebee", "Reebee", "https://www.reebee.com/"),
    CHECKOUT51("checkout51", "Checkout51", "https://www.checkout51.com/"),
    FLASHFOOD("flashfood", "Flashfood", "https://www.flashfood.com/"),
    SHOPPINGCANADA("shoppingcanada", "Shopping-Canada", "https://www.shopping-canada.com/flyers"),
    FLYERSONLINE("flyersonline", "Flyers-Online", "https://www.flyers-on-line.com/"),
    FOODHERO("foodhero", "FoodHero", "https://www.foodhero.com/flyer"),
    FLYERBOX("flyerbox", "FlyerBox", "https://www.flyerbox.ca/"),
    FLYERSALE("flyersale", "Flyer-Sale", "https://flyer-sale.com/categories/supermarkets"),
    GROCERYTRACKER("grocerytracker", "GroceryTracker", "https://grocerytracker.ca/"),

    // --- Official retailer sites, scraped with a real headless browser ---
    // (see ChromeSession / RetailerBrowserScraper), added at the student's
    // explicit request after pointing at a teammate's "SmartCart Part 2"
    // project. These are the exact sites the original proposal named and
    // excluded as out of scope (access-denied/Cloudflare/location-gated
    // responses to a plain HTTP request); a real browser executing their
    // JavaScript can get further, but is NOT guaranteed to get past every
    // site's bot-detection (Cloudflare's managed challenge in particular
    // can still block even a real headless browser) - each one simply
    // fails for that run, like any other source, if it doesn't work.
    // UNLIKE every entry above, these page URLs were NOT independently
    // verified by this assistant (no network path to them from the
    // sandbox this was built in) - they're a best-effort "/flyer" or
    // grocery-landing-page guess, cross-checked only where a teammate's
    // own captured data already confirmed the pattern (Food Basics). See
    // docs/PROJECT_PROPOSAL.md for the full deviation note, including
    // what to do if a URL below turns out to be wrong on the real site.
    WALMART("walmart", "Walmart Canada", "https://www.walmart.ca/en/cp/grocery/10126", true),
    NOFRILLS("nofrills", "No Frills", "https://www.nofrills.ca/flyer", true),
    METRO("metro", "Metro", "https://www.metro.ca/en/flyer", true),
    FRESHCO("freshco", "FreshCo", "https://www.freshco.com/flyer", true),
    FOODBASICS("foodbasics", "Food Basics", "https://www.foodbasics.ca/flyer", true),
    REALCANADIANSUPERSTORE("realcanadiansuperstore", "Real Canadian Superstore",
            "https://www.realcanadiansuperstore.ca/flyer", true),
    SHOPPERSDRUGMART("shoppersdrugmart", "Shoppers Drug Mart", "https://www.shoppersdrugmart.ca/en/flyer", true),
    WHOLESALECLUB("wholesaleclub", "Wholesale Club", "https://www.wholesaleclub.ca/flyer", true),
    ZEHRS("zehrs", "Zehrs", "https://www.zehrs.ca/flyer", true);

    private final String key;
    private final String displayName;
    private final String url;
    private final boolean needsBrowser;

    ScrapeSource(String key, String displayName, String url) {
        this(key, displayName, url, false);
    }

    ScrapeSource(String key, String displayName, String url, boolean needsBrowser) {
        this.key = key;
        this.displayName = displayName;
        this.url = url;
        this.needsBrowser = needsBrowser;
    }

    public String getKey() {
        return key;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getUrl() {
        return url;
    }

    /**
     * True for a source whose page is built by JavaScript and must be
     * rendered in a real (headless) browser to see its offers - scraped by
     * {@link RetailerBrowserScraper} instead of the plain-HTTP
     * {@link ListingScraper} that every other source uses.
     */
    public boolean needsBrowser() {
        return needsBrowser;
    }
}
