package foreverlive.modid.domain.economy.work;

import java.util.Objects;

/** Explainable, immutable result of one agent evaluating one work offer. */
public record WorkOfferEvaluation(
        WorkOfferId offerId,
        float score,
        boolean acceptable,
        boolean materialsAvailable,
        String explanation
) {
    public WorkOfferEvaluation {
        Objects.requireNonNull(offerId, "offerId");
        if (!Float.isFinite(score) || score < 0.0f) {
            throw new IllegalArgumentException("score must be finite and non-negative");
        }
        explanation = Objects.requireNonNull(explanation, "explanation").trim();
        if (explanation.isEmpty()) throw new IllegalArgumentException("explanation must not be blank");
    }
}
