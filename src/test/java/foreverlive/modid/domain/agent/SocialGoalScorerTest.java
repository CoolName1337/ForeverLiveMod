package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.RelationshipGraph;
import foreverlive.modid.domain.social.RelationshipType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SocialGoalScorerTest {
    @Test
    void positiveRelationshipsIncreaseSocialMotivation() {
        ActorId actor = ActorId.random();
        RelationshipGraph graph = new RelationshipGraph();
        graph.adjust(actor, ActorId.random(), RelationshipType.TRUST, 80.0f, 10L);
        AgentState agent = agentWithSocialNeed(actor);
        AgentDecisionEngine engine = new AgentDecisionEngine();

        float withoutGraph = socialScore(engine.evaluate(agent, 1_000L, false));
        float withGraph = socialScore(engine.evaluate(agent, 1_000L, false, graph));

        assertTrue(withGraph > withoutGraph);
    }

    @Test
    void hostilityReducesSocialMotivationWithoutErasingTheNeed() {
        ActorId actor = ActorId.random();
        RelationshipGraph graph = new RelationshipGraph();
        graph.adjust(actor, ActorId.random(), RelationshipType.HOSTILITY, 80.0f, 10L);
        AgentState agent = agentWithSocialNeed(actor);
        AgentDecisionEngine engine = new AgentDecisionEngine();

        float score = socialScore(engine.evaluate(agent, 1_000L, false, graph));

        assertTrue(score > 0.0f);
        assertTrue(score < agent.getNeed(NeedId.SOCIAL).getScore());
    }

    private static float socialScore(GoalEvaluation evaluation) {
        return evaluation.candidates().stream()
                .filter(candidate -> candidate.goalId().equals(GoalId.SOCIALIZE))
                .findFirst().orElseThrow().score();
    }

    private static AgentState agentWithSocialNeed(ActorId id) {
        AgentState agent = new AgentState(id);
        agent.configureNeed(NeedId.SOCIAL, new NeedState(1.0f, 10.0f, 0.0f, false, 20.0f));
        return agent;
    }
}
