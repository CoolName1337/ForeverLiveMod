package foreverlive.modid.domain.agent;

public final class IdleGoalScorer implements GoalScorer {
    @Override public GoalId goalId() { return GoalId.IDLE; }
    @Override public float score(AgentState agent, GoalScoringContext context) { return 5.0f; }
}
