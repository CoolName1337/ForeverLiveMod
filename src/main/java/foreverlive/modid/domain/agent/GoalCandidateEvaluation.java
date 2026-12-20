package foreverlive.modid.domain.agent;

import java.util.Objects;

/** Immutable evidence for one candidate considered during an agent decision. */
public record GoalCandidateEvaluation(
        GoalId goalId,
        String scorerId,
        float score,
        boolean selected,
        String explanation
) {
    public GoalCandidateEvaluation {
        Objects.requireNonNull(goalId, "goalId");
        scorerId = requireText(scorerId, "scorerId");
        score = Float.isFinite(score) ? Math.max(0.0f, score) : 0.0f;
        explanation = requireText(explanation, "explanation");
    }

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " must not be blank");
        return normalized;
    }
}
