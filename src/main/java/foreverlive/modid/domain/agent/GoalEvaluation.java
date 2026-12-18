package foreverlive.modid.domain.agent;

import java.util.Objects;

/** Result of a pure domain decision pass. */
public record GoalEvaluation(String bestGoalKey, float bestScore, float currentGoalScore) {
    public GoalEvaluation {
        Objects.requireNonNull(bestGoalKey, "bestGoalKey");
        if (bestGoalKey.isBlank()) throw new IllegalArgumentException("bestGoalKey must not be blank");
        bestScore = finiteNonNegative(bestScore);
        currentGoalScore = finiteNonNegative(currentGoalScore);
    }

    private static float finiteNonNegative(float value) {
        return Float.isFinite(value) ? Math.max(0.0f, value) : 0.0f;
    }
}
