package foreverlive.modid.domain.agent;

/** External facts shared by all policies during one decision pass. */
public record GoalScoringContext(long timeOfDay, boolean recentlyHurt) {
    public GoalScoringContext {
        timeOfDay = Math.floorMod(timeOfDay, 24_000L);
    }

    public boolean isNight() {
        return timeOfDay >= 13_000L && timeOfDay <= 23_000L;
    }
}
