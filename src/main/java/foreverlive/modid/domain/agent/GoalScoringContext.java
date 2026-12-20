package foreverlive.modid.domain.agent;
/** External facts shared by all policies during one decision pass. */
public record GoalScoringContext(long timeOfDay, boolean recentlyHurt, float workOpportunityUtility) {
 public GoalScoringContext(long timeOfDay, boolean recentlyHurt) { this(timeOfDay, recentlyHurt, 0.0f); }
 public GoalScoringContext {
  timeOfDay = Math.floorMod(timeOfDay, 24_000L);
  workOpportunityUtility = Float.isFinite(workOpportunityUtility)
   ? Math.clamp(workOpportunityUtility, 0.0f, 100.0f) : 0.0f;
 }
 public boolean isNight() { return timeOfDay >= 13_000L && timeOfDay <= 23_000L; }
}
