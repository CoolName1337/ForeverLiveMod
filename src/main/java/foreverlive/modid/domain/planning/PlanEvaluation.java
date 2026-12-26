package foreverlive.modid.domain.planning;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import java.util.Objects;

/** Explainable, non-binding assessment of one candidate plan. */
public record PlanEvaluation(PlanId planId, boolean resourceFeasible, double resourceCoverage,
                             double readiness, double score, ResourceBundle shortfall,
                             String explanation) {
    public PlanEvaluation {
        Objects.requireNonNull(planId);
        if (!Double.isFinite(resourceCoverage) || resourceCoverage < 0.0 || resourceCoverage > 1.0
                || !Double.isFinite(readiness) || readiness < 0.0 || readiness > 1.0
                || !Double.isFinite(score) || score < 0.0 || score > 100.0)
            throw new IllegalArgumentException("Invalid plan evaluation score");
        Objects.requireNonNull(shortfall);
        explanation = Objects.requireNonNullElse(explanation, "");
    }
}
