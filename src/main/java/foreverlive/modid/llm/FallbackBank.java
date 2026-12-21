package foreverlive.modid.llm;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** Bounded, category-aware fallback cache. Entries can be promoted from verified successful replies. */
public final class FallbackBank {
    private static final int MAX_ENTRIES = 256;
    private final Map<String, ArrayDeque<String>> entries = new ConcurrentHashMap<>();
    private final LongAdder hits = new LongAdder();

    public void remember(String category, String response) {
        if (response == null || response.isBlank() || response.length() > 1200) return;
        String key = normalize(category);
        ArrayDeque<String> queue = entries.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (queue) {
            if (queue.contains(response)) return;
            queue.addLast(response);
            while (queue.size() > MAX_ENTRIES) queue.removeFirst();
        }
    }
    public Optional<String> find(String category) {
        ArrayDeque<String> queue = entries.get(normalize(category));
        if (queue == null) return Optional.empty();
        synchronized (queue) {
            if (queue.isEmpty()) return Optional.empty();
            hits.increment();
            return Optional.of(queue.peekLast());
        }
    }
    public long hits() { return hits.sum(); }
    public int size() { return entries.values().stream().mapToInt(q -> { synchronized (q) { return q.size(); } }).sum(); }
    private static String normalize(String value) {
        if (value == null || value.isBlank()) return "general";
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9:_-]", "").substring(0,
                Math.min(48, value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9:_-]", "").length()));
    }
}
