package foreverlive.modid.llm;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Thread-safe credential rotation shared by all provider stages. */
public final class CredentialPool {
    private final List<String> credentials;
    private final long[] unavailableUntil;
    private final AtomicInteger cursor = new AtomicInteger();
    private final Clock clock;

    public CredentialPool(List<String> credentials) { this(credentials, Clock.systemUTC()); }
    CredentialPool(List<String> credentials, Clock clock) {
        this.credentials = credentials == null ? List.of()
                : credentials.stream().filter(k -> k != null && !k.isBlank()).map(String::trim).distinct().toList();
        this.unavailableUntil = new long[this.credentials.size()];
        this.clock = clock;
    }
    /** Returns an available credential, or empty string when the pool has no credentials/all are cooling down. */
    public synchronized String acquire() {
        if (credentials.isEmpty()) return "";
        long now = clock.millis();
        int start = Math.floorMod(cursor.getAndIncrement(), credentials.size());
        for (int i = 0; i < credentials.size(); i++) {
            int index = (start + i) % credentials.size();
            if (unavailableUntil[index] <= now) return credentials.get(index);
        }
        return "";
    }
    public synchronized void coolDown(String credential, Duration duration) {
        int index = credentials.indexOf(credential);
        if (index >= 0) unavailableUntil[index] = clock.millis() + Math.max(1_000, duration.toMillis());
    }
    public synchronized void markHealthy(String credential) {
        int index = credentials.indexOf(credential);
        if (index >= 0) unavailableUntil[index] = 0;
    }
    public int size() { return credentials.size(); }
    public synchronized int availableCount() {
        long now = clock.millis(); int count = 0;
        for (long until : unavailableUntil) if (until <= now) count++;
        return count;
    }
}
