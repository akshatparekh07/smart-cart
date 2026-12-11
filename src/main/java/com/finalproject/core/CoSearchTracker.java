package com.finalproject.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;


public final class CoSearchTracker { // Class responsible for tracking co-searched words in a session-based manner. It maintains a record of recently searched words for each session and counts the co-occurrences of words across different sessions. This allows for identifying related words that are frequently searched together, providing insights into user search behavior and potential associations between different search terms.

    private static final int RECENT_WINDOW = 6; // The maximum number of recent words to track for each session. This value determines how many of the most recently searched words are stored for each session, allowing for efficient tracking of co-occurrences without excessive memory usage.

    private static final int MAX_TRACKED_SESSIONS = 5000; // The maximum number of sessions to track for co-searched words. This value limits the number of unique sessions that can be stored in memory, preventing excessive memory usage and ensuring efficient performance when tracking co-occurrences across multiple sessions.

    private final Map<String, Deque<String>> recentBySession = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Integer>> coCounts = new ConcurrentHashMap<>();

    public synchronized void record(String sessionId, String word) { // Method for recording a searched word in a specific session. It updates the recent words tracked for the session and increments the co-occurrence counts for the word with other recently searched words in the same session. This allows for identifying related words that are frequently searched together, providing insights into user search behavior and potential associations between different search terms.
        if (sessionId == null || sessionId.isBlank() || word == null || word.isBlank()) {
            return;
        }
        String normalized = word.trim().toLowerCase();

        Deque<String> recent = recentBySession.get(sessionId);
        if (recent == null) {
            if (recentBySession.size() >= MAX_TRACKED_SESSIONS) { // If the maximum number of tracked sessions has been reached, the method returns without recording the new session. This prevents excessive memory usage and ensures efficient performance when tracking co-occurrences across multiple sessions.
                return; // degrade gracefully rather than growing memory without bound
            }
            recent = new ArrayDeque<>();
            recentBySession.put(sessionId, recent);
        }

        for (String other : recent) { // Iterating through the recently searched words in the session and updating the co-occurrence counts for the current word with each of the other recently searched words. This allows for identifying related words that are frequently searched together, providing insights into user search behavior and potential associations between different search terms.
            if (other.equals(normalized)) continue;
            bump(normalized, other);
            bump(other, normalized);
        }

        recent.remove(normalized); // Removing the current word from the recent words tracked for the session to avoid duplicate entries. This ensures that the recent words list only contains unique words and allows for accurate tracking of co-occurrences without redundancy.
        recent.addLast(normalized);
        while (recent.size() > RECENT_WINDOW) { // If the number of recent words tracked for the session exceeds the defined RECENT_WINDOW, the oldest word is removed from the recent words list. This ensures that only the most recent words are kept for co-occurrence tracking, allowing for efficient memory usage and accurate identification of related words based on recent search behavior.
            recent.pollFirst();
        }
    }

    private void bump(String a, String b) { // Method for incrementing the co-occurrence count of two words. It updates the coCounts map to reflect that the two words have been searched together in a session, allowing for identifying related words that are frequently searched together and providing insights into user search behavior and potential associations between different search terms.
        coCounts.computeIfAbsent(a, k -> new ConcurrentHashMap<>()).merge(b, 1, Integer::sum);
    }

    // Method for retrieving a list of words that are related to a given word based on co-occurrence counts. It returns a list of words that have been frequently searched together with the specified word, sorted by their co-occurrence counts in descending order. The number of related words returned is limited by the specified limit parameter, allowing for efficient retrieval of the most relevant related words based on user search behavior and potential associations between different search terms.
    public List<String> relatedTo(String word, int limit) {
        if (word == null || word.isBlank()) return List.of();
        Map<String, Integer> related = coCounts.get(word.trim().toLowerCase());
        if (related == null || related.isEmpty()) return List.of();
        return related.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(Math.max(0, limit))
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());
    }
}
