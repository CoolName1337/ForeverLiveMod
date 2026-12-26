package foreverlive.modid.domain.agent;

/** Focused policy that scores one goal without mutating the agent. */
public interface GoalScorer {
    GoalId goalId();
    float score(AgentState agent, GoalScoringContext context);

    /** Human-readable evidence derived from the same inputs as the score. */
    default String explain(AgentState agent, GoalScoringContext context, float score) {
        return "Scored by " + getClass().getSimpleName() + " (score " + score + ")";
    }
}
