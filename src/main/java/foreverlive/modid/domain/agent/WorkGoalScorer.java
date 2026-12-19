package foreverlive.modid.domain.agent;
import java.util.Objects;
/** Scores pursuit of work only when an actual opportunity is available. */
public final class WorkGoalScorer implements GoalScorer {
 public static final GoalId GOAL_ID = GoalId.of("goal_seek_work");
 @Override public GoalId goalId() { return GOAL_ID; }
 @Override public float score(AgentState agent, GoalScoringContext context) {
  Objects.requireNonNull(agent, "agent");
  Objects.requireNonNull(context, "context");
  return agent.workMotivation().score(context.workOpportunityUtility());
 }
}
