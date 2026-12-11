// File summary (Akshat Parekh): Saves each scrape run as JSON in scraped-data/ and reloads the latest on startup; defensive so a bad file never crashes the server.
package com.finalproject.scrape;

import com.finalproject.httpserver.Json;
import com.finalproject.model.GroceryItem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Persists scrape results to disk as JSON so live-scraped grocery data
 * survives a server restart, and the website can display it immediately on
 * startup without waiting for a fresh scrape. Every read and write here is
 * defensive on purpose: a missing, unreadable, or corrupt file must never
 * crash the scheduler or stop the server from starting - it is logged and
 * treated as "no data yet", and the rest of the app carries on normally.
 */
public final class ScrapeJsonStore {

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer");
    private static final String LATEST_FILE_NAME = "latest.json";

    private final Path directory;

    public ScrapeJsonStore(Path directory) {
        this.directory = directory;
    }

    public static final class LoadedRun {
        public final ScrapeRunReport report;
        public final List<GroceryItem> items;

        public LoadedRun(ScrapeRunReport report, List<GroceryItem> items) {
            this.report = report;
            this.items = items;
        }
    }

    /** Writes this run as both the new "latest" snapshot and a timestamped history file. Never throws. */
    public synchronized void saveRun(ScrapeRunReport report, List<GroceryItem> items) {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Could not create scraped-data directory " + directory
                    + " - this run's results will not be saved to disk (the catalog is still updated in memory).", e);
            return;
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Unexpected error preparing scraped-data directory " + directory, e);
            return;
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("report", report.toJson());
        List<Object> itemsJson = new ArrayList<>();
        for (GroceryItem item : items) {
            itemsJson.add(item.toJson());
        }
        payload.put("items", itemsJson);

        String json;
        try {
            json = Json.write(payload);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Could not serialize this run's results to JSON - nothing was saved to disk.", e);
            return;
        }

        writeAtomically(directory.resolve(LATEST_FILE_NAME), json);
        String historyName = "run-" + sanitizeFileName(report.getRunId()) + ".json";
        writeAtomically(directory.resolve(historyName), json);
    }

    private String sanitizeFileName(String runId) {
        String cleaned = runId == null ? "" : runId.replaceAll("[^A-Za-z0-9._-]", "-");
        return cleaned.isBlank() ? String.valueOf(System.currentTimeMillis()) : cleaned;
    }

    private void writeAtomically(Path target, String content) {
        Path tmp = null;
        try {
            tmp = Files.createTempFile(directory, "tmp-", ".json");
            Files.writeString(tmp, content, StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException notAtomic) {
                // Some filesystems (e.g. a network/shared mount) don't support an atomic
                // move; a plain move is still correct, just with a (harmless) smaller
                // window where the file could be briefly unreadable mid-write.
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Could not write scraped-data file " + target
                    + " (disk full, permissions, or an unsupported atomic-move on this filesystem) "
                    + "- continuing without saving it.", e);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Unexpected error writing scraped-data file " + target, e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // Best-effort cleanup only; a leftover temp file is harmless.
                }
            }
        }
    }

    /** Returns empty (never throws) if there is no saved run yet, or the file is unreadable/corrupt. */
    public Optional<LoadedRun> loadLatest() {
        Path path = directory.resolve(LATEST_FILE_NAME);
        if (!Files.exists(path)) {
            return Optional.empty();
        }
        return readRunFile(path);
    }

    /**
     * Loads up to {@code limit} of the most recent timestamped run files,
     * **oldest first** (so a caller building a time series can simply replay
     * them in order) - full item lists included, unlike {@link #listHistory},
     * which only reads each run's summary. Never throws, skips any run file
     * that can't be read.
     */
    public List<LoadedRun> listRecentRunItems(int limit) {
        List<LoadedRun> runs = new ArrayList<>();
        if (!Files.isDirectory(directory)) {
            return runs;
        }
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "run-*.json")) {
            for (Path p : stream) {
                files.add(p);
            }
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Could not list scrape history directory " + directory, e);
            return runs;
        }
        // Most-recent-first for picking which files to keep, then reversed back to
        // chronological order so the caller replays real history oldest-to-newest.
        files.sort(Comparator.comparing(Path::getFileName).reversed());
        List<Path> kept = files.size() > limit ? files.subList(0, limit) : files;
        List<Path> chronological = new ArrayList<>(kept);
        java.util.Collections.reverse(chronological);
        for (Path p : chronological) {
            readRunFile(p).ifPresent(runs::add);
        }
        return runs;
    }

    private Optional<LoadedRun> readRunFile(Path path) {
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            Map<String, Object> payload = Json.parseObject(content);

            Object reportRaw = payload.get("report");
            ScrapeRunReport report = reportRaw instanceof Map
                    ? ScrapeRunReport.fromJson(castMap(reportRaw))
                    : ScrapeRunReport.empty();

            List<GroceryItem> items = new ArrayList<>();
            Object itemsRaw = payload.get("items");
            int skipped = 0;
            if (itemsRaw instanceof List) {
                for (Object o : (List<?>) itemsRaw) {
                    try {
                        items.add(GroceryItem.fromJson(castMap(o)));
                    } catch (Exception itemEx) {
                        skipped++; // one malformed record should never discard the rest of the file
                    }
                }
            }
            final int skippedCount = skipped;
            if (skippedCount > 0) {
                LOGGER.warning(() -> "Skipped " + skippedCount + " malformed grocery record(s) while loading " + path);
            }
            return Optional.of(new LoadedRun(report, items));
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Could not read " + path + " - skipping it.", e);
            return Optional.empty();
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, path + " contains invalid or unexpected JSON - skipping it.", e);
            return Optional.empty();
        }
    }

    /** Lists past run summaries (most recent first), skipping any file that can't be read rather than failing outright. */
    public List<Map<String, Object>> listHistory(int limit) {
        List<Map<String, Object>> summaries = new ArrayList<>();
        if (!Files.isDirectory(directory)) {
            return summaries;
        }
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "run-*.json")) {
            for (Path p : stream) {
                files.add(p);
            }
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Could not list scrape history directory " + directory, e);
            return summaries;
        }
        files.sort(Comparator.comparing(Path::getFileName).reversed());
        for (Path p : files) {
            if (summaries.size() >= limit) break;
            try {
                String content = Files.readString(p, StandardCharsets.UTF_8);
                Map<String, Object> payload = Json.parseObject(content);
                Object reportRaw = payload.get("report");
                if (reportRaw instanceof Map) {
                    summaries.add(ScrapeRunReport.fromJson(castMap(reportRaw)).toJson());
                }
            } catch (Exception e) {
                LOGGER.log(Level.FINE, "Skipping unreadable scrape history file " + p, e);
            }
        }
        return summaries;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) {
        return (Map<String, Object>) o;
    }
}
