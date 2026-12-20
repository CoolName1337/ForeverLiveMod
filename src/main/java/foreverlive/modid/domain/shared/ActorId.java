package foreverlive.modid.domain.shared;

import java.util.Objects;
import java.util.UUID;

/**
 * Stable identity for a participant in the simulation.
 * It carries no actor category: NPCs, players, animals, and other world actors
 * can be referenced through the same identity contract.
 */
public record ActorId(UUID value) {
    public ActorId {
        Objects.requireNonNull(value, "value");
    }

    public static ActorId random() {
        return new ActorId(UUID.randomUUID());
    }

    public static ActorId fromUuid(UUID value) {
        return new ActorId(value);
    }

    public static ActorId parse(String value) {
        return new ActorId(UUID.fromString(value));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
