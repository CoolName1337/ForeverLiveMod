package foreverlive.modid.domain.agent;

/** Focused policy that scores one goal without mutating the agent. */
public interface GoalScorer {
    GoalId goalId();
    float score(AgentState agent, GoalScoringContext context);
}
