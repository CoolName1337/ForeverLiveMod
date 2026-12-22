package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.NeedId;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkOfferEvaluatorTest {
    private static final ResourceId LOG = new ResourceId("minecraft:oak_log");
    private static final ResourceId COIN = new ResourceId("foreverlive:coin");

    private WorkOffer offer(ActorId issuer, ResourceBundle cost, ResourceBundle reward) {
        return new WorkOffer(WorkOfferId.random(), issuer, "woodcutting", "Cut timber",
                "Collect timber", cost, reward, 0L, 100L);
    }

    @Test
    void rewardAndUrgentNeedsIncreaseUtilityWithoutForcingAcceptance() {
        AgentState agent = new AgentState(ActorId.random());
        agent.configureNeed(NeedId.HUNGER, new NeedState(2.0f, 20.0f, 0.0f, false, 10.0f));
        WorkOffer offer = offer(ActorId.random(), ResourceBundle.empty(),
                ResourceBundle.of(Map.of(COIN, 8L)));

        WorkOfferEvaluation result = new WorkOfferEvaluator().evaluate(
                agent, offer, new ResourceSnapshot(0L, ResourceBundle.empty()), false);

        assertTrue(result.acceptable());
        assertTrue(result.score() > 8.0f);
        assertTrue(result.explanation().contains("need pressure"));
    }

    @Test
    void deliveredGoodsArePricedAsTheWorkersOpportunityCost() {
        WorkOffer offer = new WorkOffer(WorkOfferId.random(), ActorId.random(), "action_woodcut",
                "Cut timber", "Deliver logs", ResourceBundle.empty(),
                ResourceBundle.of(Map.of(LOG, 3L)), ResourceBundle.of(Map.of(COIN, 2L)),
                0L, 100L, null, 1);

        WorkOfferEvaluation result = new WorkOfferEvaluator().evaluate(
                new AgentState(ActorId.random()), offer,
                new ResourceSnapshot(0L, ResourceBundle.empty()), false);

        assertFalse(result.acceptable(), "the worker should not sell three units for only two units of value");
        assertTrue(result.explanation().contains("output opportunity cost"));
    }

    @Test
    void missingMaterialsRejectTheOfferWithAnExplanation() {
        WorkOffer offer = offer(ActorId.random(), ResourceBundle.of(Map.of(LOG, 2L)),
                ResourceBundle.of(Map.of(COIN, 10L)));

        WorkOfferEvaluation result = new WorkOfferEvaluator().evaluate(
                new AgentState(ActorId.random()), offer,
                new ResourceSnapshot(0L, ResourceBundle.empty()), false);

        assertFalse(result.acceptable());
        assertFalse(result.materialsAvailable());
        assertTrue(result.explanation().contains("missing"));
    }

    @Test
    void activeCommitmentPreventsTakingAnotherContract() {
        WorkOffer offer = offer(ActorId.random(), ResourceBundle.empty(),
                ResourceBundle.of(Map.of(COIN, 10L)));

        WorkOfferEvaluation result = new WorkOfferEvaluator().evaluate(
                new AgentState(ActorId.random()), offer,
                new ResourceSnapshot(0L, ResourceBundle.empty()), true);

        assertFalse(result.acceptable());
        assertTrue(result.explanation().contains("active contract"));
    }
}
