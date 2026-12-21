package foreverlive.modid.llm;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Rotates credentials and cools down keys after throttling or transient provider failures. */
public final class ProviderKeyRotator {
    private final List<String> keys;
    private final long[] unavailableUntil;
    private final AtomicInteger cursor = new AtomicInteger();
    private final Clock clock;

    public ProviderKeyRotator(List<String> keys) { this(keys, Clock.systemUTC()); }
    ProviderKeyRotator(List<String> keys, Clock clock) {
        this.keys = keys == null ? List.of() : keys.stream().filter(k -> k != null && !k.isBlank()).toList();
        this.unavailableUntil = new long[this.keys.size()];
        this.clock = clock;
    }
    public synchronized String acquire() {
        if (keys.isEmpty()) return "";
        long now = clock.millis();
        int start = Math.floorMod(cursor.getAndIncrement(), keys.size());
        for (int i = 0; i < keys.size(); i++) {
            int index = (start + i) % keys.size();
            if (unavailableUntil[index] <= now) return keys.get(index);
        }
        return "";
    }
    public synchronized void coolDown(String key, Duration duration) {
        int index = keys.indexOf(key);
        if (index >= 0) unavailableUntil[index] = clock.millis() + Math.max(1_000, duration.toMillis());
    }
    public synchronized void markHealthy(String key) {
        int index = keys.indexOf(key);
        if (index >= 0) unavailableUntil[index] = 0;
    }
    public int size() { return keys.size(); }
    public synchronized int availableCount() {
        long now = clock.millis(); int count = 0;
        for (long until : unavailableUntil) if (until <= now) count++;
        return count;
    }
}
