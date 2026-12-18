package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.perception.ObservedActor;

public final class SafetyGoalScorer implements GoalScorer {
    @Override public GoalId goalId() { return GoalId.SAFETY; }

    @Override
    public float score(AgentState agent, GoalScoringContext context) {
        float score = 0.0f;
        for (ObservedActor actor : agent.perception().actors()) {
            if (!actor.hasCapability("hostile")) continue;
            score += actor.distanceSquared() < 16.0 ? 40.0f : 20.0f;
            if (score >= 150.0f) {
                score = 150.0f;
                break;
            }
        }
        if (context.recentlyHurt()) score += 50.0f;
        return Math.min(score, 150.0f);
    }
}
