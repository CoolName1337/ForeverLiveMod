package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;

/** A domain fact observed by one actor about another actor at game time. */
public record SocialInteractionEvent(
        ActorId observerId,
        ActorId subjectId,
        Kind kind,
        long gameTime
) {
    public enum Kind { MET, TALKED, ATTACKED, HELPED, COOPERATED, TRADED }

    public SocialInteractionEvent {
        Objects.requireNonNull(observerId, "observerId");
        Objects.requireNonNull(subjectId, "subjectId");
        Objects.requireNonNull(kind, "kind");
        if (observerId.equals(subjectId)) throw new IllegalArgumentException("An actor cannot interact with itself");
        if (gameTime < 0L) throw new IllegalArgumentException("gameTime must not be negative");
    }
}
