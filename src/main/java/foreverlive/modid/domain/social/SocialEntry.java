package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;


/**
 * Immutable relationship state toward another world actor.
 *
 * <p>The target ActorId is deliberately not tied to NpcEntity: it may identify
 * an NPC, player, animal, or another persistent creature.</p>
 */
public final class SocialEntry {
    private final ActorId targetId;
    private final float opinion;
    private final float trust;
    private final float fear;
    private final float respect;
    private final long lastInteractionTick;

    public SocialEntry(ActorId targetId, float opinion, float trust, float fear,
                       float respect, long lastInteractionTick) {
        this.targetId = java.util.Objects.requireNonNull(targetId, "targetId");
        this.opinion = clamp(opinion, -100.0f, 100.0f);
        this.trust = clamp(trust, 0.0f, 100.0f);
        this.fear = clamp(fear, 0.0f, 100.0f);
        this.respect = clamp(respect, 0.0f, 100.0f);
        this.lastInteractionTick = Math.max(0L, lastInteractionTick);
    }

    public ActorId getTargetId() {
        return targetId;
    }

    /** Overall positive or negative attitude, from -100 to 100. */
    public float getOpinion() {
        return opinion;
    }

    /** Willingness to rely on the target, from 0 to 100. */
    public float getTrust() {
        return trust;
    }

    /** Perceived danger or intimidation, from 0 to 100. */
    public float getFear() {
        return fear;
    }

    /** Esteem for the target's ability, authority, or conduct, from 0 to 100. */
    public float getRespect() {
        return respect;
    }

    public long getLastInteractionTick() {
        return lastInteractionTick;
    }

    float significance() {
        return Math.max(
                Math.max(Math.abs(opinion), fear),
                Math.max(Math.abs(trust - 50.0f), Math.abs(respect - 50.0f))
        );
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
