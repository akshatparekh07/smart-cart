package com.finalproject.app;

import com.finalproject.core.SearchFrequencyTracker;
import com.finalproject.data.DataStore;
import com.finalproject.data.GroceryCatalog;
import com.finalproject.feed.GroceryDealsFeed;
import com.finalproject.httpserver.ApiHandler;
import com.finalproject.httpserver.StaticFileHandler;
import com.finalproject.httpserver.handlers.BasketHandler;
import com.finalproject.httpserver.handlers.BrowseHandler;
import com.finalproject.httpserver.handlers.CompareHandler;
import com.finalproject.httpserver.handlers.CrawlHandler;
import com.finalproject.httpserver.handlers.FrequencyCountHandler;
import com.finalproject.httpserver.handlers.HealthHandler;
import com.finalproject.httpserver.handlers.InvertedIndexHandler;
import com.finalproject.httpserver.handlers.PageRankingHandler;
import com.finalproject.httpserver.handlers.SavingsHandler;
import com.finalproject.httpserver.handlers.ScrapeHandler;
import com.finalproject.httpserver.handlers.SearchFrequencyHandler;
import com.finalproject.httpserver.handlers.SpellCheckHandler;
import com.finalproject.httpserver.handlers.TrendingFeedHandler;
import com.finalproject.httpserver.handlers.ValidationHandler;
import com.finalproject.httpserver.handlers.WatchlistCheckHandler;
import com.finalproject.httpserver.handlers.WordCompletionHandler;
import com.finalproject.core.SpellChecker;
import com.finalproject.core.WordCompletion;
import com.finalproject.scrape.ScrapeJsonStore;
import com.finalproject.scrape.ScrapeScheduler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Application entry point: loads the bundled demo dataset, wires up every
 * feature against a single shared {@link DataStore}, and starts a REST API +
 * static-site GUI on one embedded HTTP server.
 *
 * Deliberately uses only the JDK (com.sun.net.httpserver.HttpServer) rather
 * than a web framework, so the whole backend builds and runs with nothing
 * more than a JDK 11+ install - no Maven/network access required at runtime.
 */
public final class Main {

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");

    public static void main(String[] args) {
        int port = resolvePort(args);

        DataStore dataStore = new DataStore();
        GroceryCatalog groceryCatalog = new GroceryCatalog();
        try {
            Path datasetPath = resolveDatasetPath();
            // DataStore (Spell Checking, Word Completion, Frequency Count,
            // Page Ranking, Inverted Indexing) loads the bundled dataset as
            // before. GroceryCatalog also seeds itself from the same CSV, at
            // the student's explicit request, so Compare Groceries has
            // results immediately at startup rather than waiting for the
            // first live scrape - but as a one-time seed blended in at the
            // SAME priority as live/manual offers, not a separate
            // lower-priority fallback tier (that's the deviation from the
            // original CSV-as-fallback design; see docs/PROJECT_PROPOSAL.md).
            dataStore.loadInitialDataset(datasetPath);
            groceryCatalog.seedFromCsv(datasetPath);
            LOGGER.info(() -> "Loaded " + dataStore.documentCount() + " documents / "
                    + dataStore.getVocabularyTrie().size() + " vocabulary words from " + datasetPath
                    + "; seeded " + groceryCatalog.seedItemCount()
                    + " Compare Groceries offers from the same file (blended with live/manual data)");
        } catch (Exception e) {
            // Startup must never hard-fail just because the optional demo
            // dataset couldn't be located; the server still works for live
            // crawling and all the stateless regex/validation endpoints.
            LOGGER.log(Level.WARNING, "Starting without the bundled demo dataset.", e);
        }

        SearchFrequencyTracker searchFrequencyTracker = new SearchFrequencyTracker();

        // Live-scraping subsystem: restores any previously-saved scrape (so a
        // restart doesn't lose live data), then schedules the recurring
        // weekly run. Wrapped defensively - if this subsystem fails to start
        // for any reason, the rest of the server (bundled dataset, generic
        // crawl, all text-mining features) must still come up normally.
        ScrapeScheduler scrapeScheduler = null;
        ScrapeJsonStore scrapeStore = null;
        try {
            scrapeStore = new ScrapeJsonStore(resolveScrapedDataDir());
            scrapeScheduler = new ScrapeScheduler(groceryCatalog, scrapeStore);
            scrapeScheduler.start();
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Could not start the live grocery-deal scrape scheduler; "
                    + "the Compare Groceries feature will still work with the bundled dataset, but "
                    + "/api/scrape/* will not be available this session.", e);
        }

        // External "real trending deals" feed (see feed/GroceryDealsFeed.java) -
        // wrapped the same defensive way: if this never manages to fetch
        // anything (offline, site down, feed format changed), the rest of the
        // server - and the existing, always-real search-frequency Trending
        // data - must still work exactly as before.
        GroceryDealsFeed dealsFeed = new GroceryDealsFeed();
        try {
            dealsFeed.start();
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not start the external grocery-deals feed refresher; "
                    + "Trending will still show real search-usage data, just without the external deals section.", e);
        }

        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
            server.setExecutor(Executors.newFixedThreadPool(16));

            registerRoutes(server, dataStore, groceryCatalog, searchFrequencyTracker, scrapeScheduler, scrapeStore, dealsFeed);

            final ScrapeScheduler schedulerForShutdown = scrapeScheduler;
            final GroceryDealsFeed dealsFeedForShutdown = dealsFeed;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                if (schedulerForShutdown != null) {
                    schedulerForShutdown.stop();
                }
                dealsFeedForShutdown.stop();
            }, "scrape-scheduler-shutdown"));

            server.start();
            LOGGER.info(() -> "COMP 8547 Final Project server listening on http://localhost:" + port
                    + "  (open that URL in a browser for the GUI)");
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Could not start HTTP server on port " + port
                    + ". Is something else already using it?", e);
            System.exit(1);
        }
    }

    private static void registerRoutes(HttpServer server, DataStore dataStore, GroceryCatalog groceryCatalog,
                                        SearchFrequencyTracker tracker, ScrapeScheduler scrapeScheduler,
                                        ScrapeJsonStore scrapeStore, GroceryDealsFeed dealsFeed) {
        HealthHandler health = new HealthHandler(dataStore, groceryCatalog);
        CompareHandler compare = new CompareHandler(groceryCatalog, dataStore, scrapeScheduler, tracker,
                new com.finalproject.core.CoSearchTracker());
        BrowseHandler browse = new BrowseHandler(groceryCatalog, scrapeScheduler);
        BasketHandler basket = new BasketHandler(groceryCatalog);
        WatchlistCheckHandler watchlistCheck = new WatchlistCheckHandler(groceryCatalog);
        SavingsHandler savings = new SavingsHandler(groceryCatalog, scrapeScheduler);
        CrawlHandler crawl = new CrawlHandler(dataStore);
        SearchFrequencyHandler searchFrequency = new SearchFrequencyHandler(tracker, groceryCatalog);
        ValidationHandler validation = new ValidationHandler();
        TrendingFeedHandler trendingFeed = new TrendingFeedHandler(dealsFeed);
        WordCompletionHandler wordCompletion = new WordCompletionHandler(new WordCompletion(dataStore.getVocabularyTrie()));
        SpellCheckHandler spellCheck = new SpellCheckHandler(
                new SpellChecker(dataStore.getVocabularyTrie(), dataStore.getVocabularyWords()));
        FrequencyCountHandler frequencyCount = new FrequencyCountHandler(dataStore);
        PageRankingHandler pageRanking = new PageRankingHandler(dataStore, groceryCatalog);
        InvertedIndexHandler invertedIndex = new InvertedIndexHandler(dataStore);

        server.createContext("/api/health", ApiHandler.of(Set.of("GET"), health::handle));
        server.createContext("/api/compare", ApiHandler.of(Set.of("GET"), compare::handle));
        server.createContext("/api/browse", ApiHandler.of(Set.of("GET"), browse::handle));
        server.createContext("/api/basket", ApiHandler.of(Set.of("POST"), basket::handle));
        server.createContext("/api/watchlist/check", ApiHandler.of(Set.of("POST"), watchlistCheck::handle));
        server.createContext("/api/savings", ApiHandler.of(Set.of("GET"), savings::handle));
        server.createContext("/api/crawl", ApiHandler.of(Set.of("POST"), crawl::handle));
        server.createContext("/api/searchfrequency", ApiHandler.of(Set.of("POST"), searchFrequency::record));
        server.createContext("/api/searchfrequency/top", ApiHandler.of(Set.of("GET"), searchFrequency::top));
        server.createContext("/api/trending/deals", ApiHandler.of(Set.of("GET"), trendingFeed::handle));
        server.createContext("/api/validate/email", ApiHandler.of(Set.of("POST"), validation::validateEmail));
        server.createContext("/api/validate/phone", ApiHandler.of(Set.of("POST"), validation::validatePhone));
        server.createContext("/api/wordcompletion", ApiHandler.of(Set.of("GET"), wordCompletion::handle));
        server.createContext("/api/spellcheck", ApiHandler.of(Set.of("GET"), spellCheck::handle));
        server.createContext("/api/frequencycount", ApiHandler.of(Set.of("POST"), frequencyCount::handle));
        server.createContext("/api/pageranking", ApiHandler.of(Set.of("GET"), pageRanking::handle));
        server.createContext("/api/invertedindex", ApiHandler.of(Set.of("GET"), invertedIndex::handle));

        // Live-scraping endpoints are only registered if the scheduler started
        // successfully; a failure there must never prevent the rest of the API
        // (and the GUI) from being served.
        if (scrapeScheduler != null && scrapeStore != null) {
            ScrapeHandler scrape = new ScrapeHandler(scrapeScheduler, scrapeStore);
            server.createContext("/api/scrape/status", ApiHandler.of(Set.of("GET"), scrape::status));
            server.createContext("/api/scrape/sources", ApiHandler.of(Set.of("GET"), scrape::sources));
            server.createContext("/api/scrape/run", ApiHandler.of(Set.of("POST"), scrape::run));
            server.createContext("/api/scrape/history", ApiHandler.of(Set.of("GET"), scrape::history));
        } else {
            LOGGER.warning("Skipping /api/scrape/* routes because the scrape scheduler failed to start.");
        }

        // Everything else falls through to the bundled static GUI.
        server.createContext("/", new StaticFileHandler(resolveStaticRoot()));
    }

    private static int resolvePort(String[] args) {
        String fromEnv = System.getenv("PORT");
        String fromArgs = args.length > 0 ? args[0] : null;
        String raw = fromArgs != null ? fromArgs : fromEnv;
        if (raw == null || raw.isBlank()) {
            return 8080;
        }
        try {
            int port = Integer.parseInt(raw.trim());
            if (port < 1 || port > 65535) {
                LOGGER.warning("Ignoring out-of-range port '" + raw + "', using 8080 instead.");
                return 8080;
            }
            return port;
        } catch (NumberFormatException e) {
            LOGGER.warning("Ignoring invalid port '" + raw + "', using 8080 instead.");
            return 8080;
        }
    }

    private static final String[] STATIC_RESOURCE_FILES = {
            "static/index.html", "static/css/style.css", "static/js/app.js"
    };
    private static final String DATASET_RESOURCE = "data/COMP8547_Assignment2_MasterDataset.csv";

    /**
     * Resources are looked up in two ways depending on how the app is run:
     *  1. Dev mode (IDE / `mvn exec:java` / `java -cp out ...` from the
     *     project root): the files are read straight from
     *     src/main/resources on disk - nothing to extract, instant startup.
     *  2. Packaged mode (`java -jar comp8547-final-project.jar`): the files
     *     live inside the jar and are only reachable through the
     *     classloader, but the static-file server and CSV loader both work
     *     on java.nio.file.Path, so they are copied out to a temp directory
     *     once at startup and served/read from there.
     */
    private static Path resolveDatasetPath() {
        Path direct = Path.of("src", "main", "resources", DATASET_RESOURCE);
        if (java.nio.file.Files.exists(direct)) {
            return direct;
        }
        Path extracted = extractClasspathResourceToTemp(DATASET_RESOURCE);
        return extracted != null ? extracted : Path.of(DATASET_RESOURCE);
    }

    /**
     * Where live-scraped results are written and read back from, as JSON.
     * Deliberately a plain top-level folder next to wherever the app is
     * launched from (NOT under src/main/resources, which is compiled source
     * and doesn't exist at all next to a packaged jar) - this is generated
     * runtime data, not a bundled resource, and survives a restart either way.
     */
    private static Path resolveScrapedDataDir() {
        return Path.of("scraped-data");
    }

    private static Path resolveStaticRoot() {
        Path direct = Path.of("src", "main", "resources", "static");
        if (java.nio.file.Files.exists(direct)) {
            return direct;
        }
        try {
            Path tempRoot = java.nio.file.Files.createTempDirectory("comp8547-static-");
            tempRoot.toFile().deleteOnExit();
            for (String resource : STATIC_RESOURCE_FILES) {
                Path target = tempRoot.resolve(resource.substring("static/".length()));
                copyClasspathResource(resource, target);
            }
            return tempRoot;
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Could not extract bundled static site; the GUI will not be served.", e);
            return Path.of("static");
        }
    }

    private static Path extractClasspathResourceToTemp(String resourcePath) {
        try {
            Path tempFile = java.nio.file.Files.createTempFile("comp8547-dataset-", ".csv");
            tempFile.toFile().deleteOnExit();
            copyClasspathResource(resourcePath, tempFile);
            return tempFile;
        } catch (IOException e) {
            return null;
        }
    }

    private static void copyClasspathResource(String resourcePath, Path target) throws IOException {
        try (var in = Main.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IOException("Classpath resource not found: " + resourcePath);
            }
            java.nio.file.Files.createDirectories(target.getParent());
            java.nio.file.Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
