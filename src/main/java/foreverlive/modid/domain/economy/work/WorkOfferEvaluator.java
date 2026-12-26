package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.economy.resource.ResourcePriceBook;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;

import java.util.Objects;

/**
 * Utility-based offer evaluation. It advises an agent; it never accepts an offer
 * or assigns work. Economic value is compared in common exchange-value units,
 * not by adding incomparable item counts.
 */
public final class WorkOfferEvaluator {
    private static final float MINIMUM_ACCEPTANCE_SCORE = 1.0f;
    private final ResourcePriceBook prices;

    public WorkOfferEvaluator() {
        this(new ResourcePriceBook());
    }

    public WorkOfferEvaluator(ResourcePriceBook prices) {
        this.prices = Objects.requireNonNull(prices, "prices");
    }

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

        double rewardValue = prices.valueOf(offer.reward());
        double materialCost = prices.valueOf(offer.requiredMaterials());
        double outputOpportunityCost = prices.valueOf(offer.expectedOutput());
        double netValue = rewardValue - materialCost - outputOpportunityCost;
        if (netValue <= 0.0) {
            return new WorkOfferEvaluation(offer.id(), 0.0f, false, true,
                    "Offer has no positive net exchange value: reward "
                            + format(rewardValue) + " minus material opportunity cost "
                            + format(materialCost) + " minus output opportunity cost "
                            + format(outputOpportunityCost));
        }

        // Personal need pressure raises the marginal value of earning resources,
        // but an offer remains optional and can still be rejected.
        float needPressure = 0.0f;
        for (NeedState need : agent.needs().values()) {
            needPressure = Math.max(needPressure, need.getScore());
        }
        float urgencyMultiplier = 1.0f + Math.min(1.0f, needPressure / 100.0f);
        float moodMultiplier = 0.9f + agent.personality().getMood() / 500.0f;
        float score = (float) Math.min(1000.0, netValue * urgencyMultiplier * moodMultiplier);

        boolean acceptable = score >= MINIMUM_ACCEPTANCE_SCORE;
        String explanation = "Reward value " + format(rewardValue)
                + ", material opportunity cost " + format(materialCost)
                + ", delivered-output opportunity cost " + format(outputOpportunityCost)
                + ", net exchange value " + format(netValue)
                + ", personal need pressure " + format(needPressure)
                + ", mood " + format(agent.personality().getMood())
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
