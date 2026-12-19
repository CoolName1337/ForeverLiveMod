package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;

import java.util.Objects;

/**
 * Utility-based offer evaluation. This policy advises an agent; it never accepts
 * an offer or assigns work. The caller supplies the current contract constraint.
 */
public final class WorkOfferEvaluator {
    private static final float MINIMUM_ACCEPTANCE_SCORE = 1.0f;

    public WorkOfferEvaluation evaluate(
            AgentState agent,
            WorkOffer offer,
            ResourceSnapshot resources,
            boolean alreadyHasActiveContract
    ) {
        Objects.requireNonNull(agent, "agent");
        Objects.requireNonNull(offer, "offer");
        Objects.requireNonNull(resources, "resources");

        boolean materialsAvailable = resources.contains(offer.requiredMaterials());
        if (alreadyHasActiveContract) {
            return rejected(offer, materialsAvailable,
                    "Already committed to an active contract; this agent will not take another obligation");
        }
        if (!materialsAvailable) {
            return rejected(offer, false,
                    "Required materials are missing; available inventory does not cover the offer's material cost");
        }

        double rewardUnits = offer.reward().amounts().values().stream()
                .mapToDouble(Long::doubleValue).sum();
        double materialUnits = offer.requiredMaterials().amounts().values().stream()
                .mapToDouble(Long::doubleValue).sum();

        // Urgent needs increase the value of earning resources, but do not force acceptance.
        float needPressure = 0.0f;
        for (NeedState need : agent.needs().values()) {
            needPressure = Math.max(needPressure, need.getScore());
        }
        float urgencyMultiplier = 1.0f + Math.min(1.0f, needPressure / 100.0f);
        float moodMultiplier = 0.9f + agent.personality().getMood() / 500.0f;
        float materialPenalty = (float) Math.min(0.75, materialUnits / Math.max(1.0, rewardUnits) * 0.25);
        float score = (float) Math.min(1000.0,
                Math.max(0.0, rewardUnits * urgencyMultiplier * moodMultiplier * (1.0f - materialPenalty)));

        boolean acceptable = score >= MINIMUM_ACCEPTANCE_SCORE;
        String explanation = "Reward value " + format(rewardUnits)
                + ", need pressure " + format(needPressure)
                + ", mood " + format(agent.personality().getMood())
                + ", material cost " + format(materialUnits)
                + "; calculated utility " + format(score)
                + (acceptable ? " meets the acceptance threshold" : " is below the acceptance threshold");
        return new WorkOfferEvaluation(offer.id(), score, acceptable, true, explanation);
    }

    private static WorkOfferEvaluation rejected(WorkOffer offer, boolean materialsAvailable, String reason) {
        return new WorkOfferEvaluation(offer.id(), 0.0f, false, materialsAvailable, reason);
    }

    private static String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }
}
