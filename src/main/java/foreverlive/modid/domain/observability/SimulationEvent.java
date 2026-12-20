package foreverlive.modid.domain.observability;

import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;

/** Immutable, compact event-journal entry. */
public record SimulationEvent(
        long sequence,
        long gameTime,
        ActorId actorId,
        SimulationEventType type,
        String subject,
        String summary
) {
    public SimulationEvent {
        if (sequence <= 0L) throw new IllegalArgumentException("sequence must be positive");
        gameTime = Math.max(0L, gameTime);
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(type, "type");
        subject = requireText(subject, "subject");
        summary = requireText(summary, "summary");
    }

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " must not be blank");
        return normalized;
    }
}
