package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Bounded, actor-oriented record of witnessed social events.
 *
 * <p>The relationship graph is the current social state; this journal is the
 * evidence trail explaining how that state was formed. Events are directed:
 * an event belongs to the observer who witnessed or experienced it.</p>
 */
public final class SocialHistory {
    private static final int MAX_EVENTS_PER_OBSERVER = 64;
    private static final int MAX_EVENTS_WORLD = 8_192;

    private final List<SocialInteractionEvent> events = new ArrayList<>();

    /**
     * Adds an event once. Exact duplicates are ignored so adapter retries do
     * not multiply relationship evidence.
     */
    public boolean record(SocialInteractionEvent event) {
        Objects.requireNonNull(event, "event");
        if (events.contains(event)) return false;

        long actorEvents = events.stream()
                .filter(existing -> existing.observerId().equals(event.observerId()))
                .count();
        if (actorEvents >= MAX_EVENTS_PER_OBSERVER) {
            events.stream()
                    .filter(existing -> existing.observerId().equals(event.observerId()))
                    .min(Comparator.comparingLong(SocialInteractionEvent::gameTime))
                    .ifPresent(events::remove);
        }

        if (events.size() >= MAX_EVENTS_WORLD) {
            events.stream()
                    .min(Comparator.comparingLong(SocialInteractionEvent::gameTime))
                    .ifPresent(events::remove);
        }
        events.add(event);
        return true;
    }

    /** Restores a bounded snapshot, discarding duplicate and invalid null entries. */
    public void restore(List<SocialInteractionEvent> snapshot) {
        events.clear();
        if (snapshot == null) return;
        snapshot.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingLong(SocialInteractionEvent::gameTime))
                .forEach(this::record);
    }

    public List<SocialInteractionEvent> eventsObservedBy(ActorId observer) {
        Objects.requireNonNull(observer, "observer");
        return events.stream()
                .filter(event -> event.observerId().equals(observer))
                .sorted(Comparator.comparingLong(SocialInteractionEvent::gameTime))
                .toList();
    }

    public List<SocialInteractionEvent> recentEvents(ActorId observer, long now, long windowTicks) {
        Objects.requireNonNull(observer, "observer");
        if (now < 0L || windowTicks < 0L) throw new IllegalArgumentException("time values must not be negative");
        long cutoff = Math.max(0L, now - windowTicks);
        return events.stream()
                .filter(event -> event.observerId().equals(observer)
                        && event.gameTime() >= cutoff && event.gameTime() <= now)
                .sorted(Comparator.comparingLong(SocialInteractionEvent::gameTime))
                .toList();
    }

    public boolean interactedRecently(ActorId observer, ActorId subject,
                                      SocialInteractionEvent.Kind kind, long now, long windowTicks) {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(kind, "kind");
        return recentEvents(observer, now, windowTicks).stream()
                .anyMatch(event -> event.subjectId().equals(subject) && event.kind() == kind);
    }

    public List<SocialInteractionEvent> snapshot() {
        return List.copyOf(events);
    }

    public int size() {
        return events.size();
    }
}
