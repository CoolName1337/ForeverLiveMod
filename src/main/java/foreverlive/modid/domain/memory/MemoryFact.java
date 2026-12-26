package foreverlive.modid.domain.memory;

import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;
import java.util.Set;

/** A Minecraft-independent fact known by an agent. A fact may refer to an actor, a place, or both. */
public record MemoryFact(
        String category,
        Set<String> tags,
        int importance,
        long observedAtTick,
        long expiresAtTick,
        ActorId subjectId,
        WorldPosition position
) {
    public MemoryFact {
        Objects.requireNonNull(category, "category");
        if (category.isBlank()) throw new IllegalArgumentException("category must not be blank");
        tags = Set.copyOf(Objects.requireNonNull(tags, "tags"));
        importance = Math.clamp(importance, 0, 100);
        observedAtTick = Math.max(0L, observedAtTick);
        if (expiresAtTick < -1L) expiresAtTick = -1L;
        if (subjectId == null && position == null) {
            throw new IllegalArgumentException("A memory fact must identify an actor or a position");
        }
    }

    public boolean isPersistent() {
        return expiresAtTick == -1L;
    }

    public boolean isExpired(long currentTick) {
        return !isPersistent() && currentTick > expiresAtTick;
    }

    public boolean hasTag(String tag) {
        return tags.contains(Objects.requireNonNull(tag, "tag"));
    }
}
