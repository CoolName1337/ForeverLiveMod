package foreverlive.modid.domain.agent;

import java.util.List;
import java.util.Objects;

/**
 * Explainable record of one completed goal arbitration and its application outcome.
 * The timestamp is domain/game time supplied by the caller, never a wall clock.
 */
public record DecisionTrace(
        long gameTime,
        GoalId incumbentGoal,
        GoalId preferredGoal,
        GoalId activeGoalAfterDecision,
        float preferredScore,
        float incumbentScore,
        Outcome outcome,
        List<GoalCandidateEvaluation> candidates,
        String explanation
) {
    public enum Outcome {
        APPLIED,
        ALREADY_ACTIVE,
        HELD_BY_HYSTERESIS
    }

    public DecisionTrace {
        Objects.requireNonNull(incumbentGoal, "incumbentGoal");
        Objects.requireNonNull(preferredGoal, "preferredGoal");
        Objects.requireNonNull(activeGoalAfterDecision, "activeGoalAfterDecision");
        Objects.requireNonNull(outcome, "outcome");
        candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
        explanation = Objects.requireNonNull(explanation, "explanation").trim();
        if (explanation.isEmpty()) throw new IllegalArgumentException("explanation must not be blank");
        preferredScore = finiteNonNegative(preferredScore);
        incumbentScore = finiteNonNegative(incumbentScore);
    }

    private static float finiteNonNegative(float value) {
        return Float.isFinite(value) ? Math.max(0.0f, value) : 0.0f;
    }
}
