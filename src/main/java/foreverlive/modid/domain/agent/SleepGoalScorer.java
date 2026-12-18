package foreverlive.modid.domain.agent;

public final class SleepGoalScorer implements GoalScorer {
    @Override public GoalId goalId() { return GoalId.SLEEP; }

    @Override
    public float score(AgentState agent, GoalScoringContext context) {
        NeedState need = agent.getNeed(NeedId.SLEEP);
        if (need == null) return 0.0f;
        float value = need.getValue();
        float deficit = 100.0f - value;
        if (GoalId.SLEEP.equals(agent.activeGoal() == null ? null : agent.activeGoal().id()))
            return value < 95.0f ? 80.0f : 0.0f;
        if (context.isNight()) return deficit > 30.0f ? deficit + 40.0f : 0.0f;
        return Math.max(0.0f, deficit - 50.0f);
    }
}
