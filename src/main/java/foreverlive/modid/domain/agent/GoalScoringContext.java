package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.RelationshipGraph;

/** External facts shared by all policies during one decision pass. */
public record GoalScoringContext(
        long timeOfDay,
        boolean recentlyHurt,
        ActorId actorId,
        RelationshipGraph relationships
) {
    public GoalScoringContext(long timeOfDay, boolean recentlyHurt) {
        this(timeOfDay, recentlyHurt, null, null);
    }

    public GoalScoringContext {
        timeOfDay = Math.floorMod(timeOfDay, 24_000L);
        if ((actorId == null) != (relationships == null)) {
            throw new IllegalArgumentException("actorId and relationships must be supplied together");
        }
    }

    public boolean isNight() { return timeOfDay >= 13_000L && timeOfDay <= 23_000L; }
    public boolean hasSocialContext() { return actorId != null; }
}
