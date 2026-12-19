package foreverlive.modid.domain.observability;

import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Bounded append-only-in-memory journal. Oldest entries are evicted at capacity. */
public final class EventJournal {
    private final int capacity;
    private final ArrayDeque<SimulationEvent> events = new ArrayDeque<>();
    private long nextSequence = 1L;

    public EventJournal(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
    }

    public synchronized SimulationEvent append(
            long gameTime, ActorId actorId, SimulationEventType type, String subject, String summary) {
        SimulationEvent event = new SimulationEvent(
                nextSequence++, gameTime, Objects.requireNonNull(actorId, "actorId"),
                Objects.requireNonNull(type, "type"), subject, summary);
        if (events.size() == capacity) events.removeFirst();
        events.addLast(event);
        return event;
    }

    /** Returns at most limit events newer than the supplied cursor, oldest first. */
    public synchronized List<SimulationEvent> readAfter(long sequence, int limit) {
        if (limit <= 0) return List.of();
        List<SimulationEvent> result = new ArrayList<>(Math.min(limit, events.size()));
        for (SimulationEvent event : events) {
            if (event.sequence() > sequence) {
                result.add(event);
                if (result.size() == limit) break;
            }
        }
        return List.copyOf(result);
    }

    public synchronized long latestSequence() {
        return nextSequence - 1L;
    }

    /** Oldest retained sequence, or the next sequence when the journal is empty. */
    public synchronized long oldestSequence() {
        return events.isEmpty() ? nextSequence : events.getFirst().sequence();
    }

    /** True when a consumer's cursor predates entries already evicted from this bounded journal. */
    public synchronized boolean hasGapAfter(long sequence) {
        return !events.isEmpty() && sequence < events.getFirst().sequence() - 1L;
    }

    public synchronized int size() {
        return events.size();
    }

    public int capacity() {
        return capacity;
    }
}
