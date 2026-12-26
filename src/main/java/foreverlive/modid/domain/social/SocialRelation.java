package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;

/**
 * A directed, typed edge in the social graph.
 * Strength is interpreted by relation type; positive and negative values are
 * both valid (for example, trust can be damaged and rivalry can cool down).
 */
public record SocialRelation(
        ActorId source,
        ActorId target,
        RelationshipType type,
        float strength,
        long observedAt
) {
    public SocialRelation {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(type, "type");
        if (source.equals(target)) throw new IllegalArgumentException("Self-relations are not graph edges");
        if (!Float.isFinite(strength) || strength < -100.0f || strength > 100.0f) {
            throw new IllegalArgumentException("strength must be between -100 and 100");
        }
        if (observedAt < 0L) throw new IllegalArgumentException("observedAt must not be negative");
    }
}
