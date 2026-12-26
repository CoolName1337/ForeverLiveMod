package foreverlive.modid.domain.agent;

import java.util.List;
import java.util.Objects;

/** Result of a pure domain decision pass, including evidence for every candidate. */
public record GoalEvaluation(
        GoalId bestGoalId,
        float bestScore,
        float currentGoalScore,
        List<GoalCandidateEvaluation> candidates
) {
    public GoalEvaluation {
        Objects.requireNonNull(bestGoalId, "bestGoalId");
        bestScore = finiteNonNegative(bestScore);
        currentGoalScore = finiteNonNegative(currentGoalScore);
        candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
    }

    /** Source-compatible constructor for callers that only need aggregate scores. */
    public GoalEvaluation(GoalId bestGoalId, float bestScore, float currentGoalScore) {
        this(bestGoalId, bestScore, currentGoalScore, List.of());
    }

    private static float finiteNonNegative(float value) {
        return Float.isFinite(value) ? Math.max(0.0f, value) : 0.0f;
    }
}
