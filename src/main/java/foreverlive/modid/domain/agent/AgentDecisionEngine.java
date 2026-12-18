package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.perception.ObservedActor;

import java.util.Map;
import java.util.Objects;

/**
 * Pure utility-based goal scoring. The caller supplies only world-clock and immediate-damage
 * facts; all agent needs and sensed actors come from the domain aggregate.
 */
public final class AgentDecisionEngine {
    public GoalEvaluation evaluate(AgentState agent, long timeOfDay, boolean recentlyHurt) {
        Objects.requireNonNull(agent, "agent");
        GoalId currentGoal = agent.activeGoal() == null ? null : agent.activeGoal().id();
        GoalId bestGoal = GoalId.IDLE;
        float bestScore = 5.0f;
        float currentScore = GoalId.IDLE.equals(currentGoal) ? bestScore : 0.0f;

        boolean night = timeOfDay >= 13_000L && timeOfDay <= 23_000L;
        for (Map.Entry<String, NeedState> entry : agent.needs().entrySet()) {
            GoalId candidate = GoalId.of(entry.getKey());
            NeedState need = entry.getValue();
            float score;

            if (GoalId.SLEEP.equals(candidate)) {
                float value = need.getValue();
                float deficit = 100.0f - value;
                if (GoalId.SLEEP.equals(currentGoal)) {
                    score = value < 95.0f ? 80.0f : 0.0f;
                } else if (night) {
                    score = deficit > 30.0f ? deficit + 40.0f : 0.0f;
                } else {
                    score = Math.max(0.0f, deficit - 50.0f);
                }
            } else if (GoalId.SAFETY.equals(candidate)) {
                score = threatScore(agent, recentlyHurt);
            } else if (GoalId.IDLE.equals(candidate)) {
                score = 5.0f;
            } else {
                score = need.getScore();
            }

            if (!Float.isFinite(score) || score < 0.0f) score = 0.0f;
            if (candidate.equals(currentGoal)) currentScore = score;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = candidate;
            }
        }
        return new GoalEvaluation(bestGoal, bestScore, currentScore);
    }

    private static float threatScore(AgentState agent, boolean recentlyHurt) {
        float score = 0.0f;
        for (ObservedActor actor : agent.perception().actors()) {
            if (!actor.hasCapability("hostile")) continue;
            score += actor.distanceSquared() < 16.0 ? 40.0f : 20.0f;
            if (score >= 150.0f) {
                score = 150.0f;
                break;
            }
        }
        if (recentlyHurt) score += 50.0f;
        return Math.min(score, 150.0f);
    }
}
