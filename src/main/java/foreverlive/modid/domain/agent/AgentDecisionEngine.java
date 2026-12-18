package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.perception.ObservedActor;

import java.util.Map;
import java.util.Objects;

/**
 * Pure utility-based goal scoring. The caller supplies only world-clock and immediate-damage
 * facts; all agent needs and sensed actors come from the domain aggregate.
 */
public final class AgentDecisionEngine {
    private static final String SLEEP_GOAL = "need_sleep";
    private static final String SAFETY_GOAL = "need_safety";
    private static final String IDLE_GOAL = "need_idle";

    public GoalEvaluation evaluate(AgentState agent, long timeOfDay, boolean recentlyHurt) {
        Objects.requireNonNull(agent, "agent");
        String currentKey = agent.activeGoal() == null ? null : agent.activeGoal().key();
        String bestKey = IDLE_GOAL;
        float bestScore = 5.0f;
        float currentScore = IDLE_GOAL.equals(currentKey) ? bestScore : 0.0f;

        boolean night = timeOfDay >= 13_000L && timeOfDay <= 23_000L;
        for (Map.Entry<String, NeedState> entry : agent.needs().entrySet()) {
            String key = entry.getKey();
            NeedState need = entry.getValue();
            float score;

            if (SLEEP_GOAL.equals(key)) {
                float value = need.getValue();
                float deficit = 100.0f - value;
                if (SLEEP_GOAL.equals(currentKey)) {
                    score = value < 95.0f ? 80.0f : 0.0f;
                } else if (night) {
                    score = deficit > 30.0f ? deficit + 40.0f : 0.0f;
                } else {
                    score = Math.max(0.0f, deficit - 50.0f);
                }
            } else if (SAFETY_GOAL.equals(key)) {
                score = threatScore(agent, recentlyHurt);
            } else if (IDLE_GOAL.equals(key)) {
                score = 5.0f;
            } else {
                score = need.getScore();
            }

            if (!Float.isFinite(score) || score < 0.0f) score = 0.0f;
            if (key.equals(currentKey)) currentScore = score;
            if (score > bestScore) {
                bestScore = score;
                bestKey = key;
            }
        }
        return new GoalEvaluation(bestKey, bestScore, currentScore);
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
