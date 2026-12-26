package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AgentDecisionEngineTest {
    @Test
    void recordsEveryCandidateAndMarksTheHighestScoringOne() {
        GoalId work = GoalId.of("goal_work");
        GoalId rest = GoalId.of("goal_rest");
        GoalScorer workScorer = scorer(work, 42.0f, "Work is worthwhile");
        GoalScorer restScorer = scorer(rest, 18.0f, "Rest is not urgent");

        AgentDecisionEngine engine = new AgentDecisionEngine(List.of(workScorer, restScorer));
        GoalEvaluation evaluation = engine.evaluate(new AgentState(ActorId.random()), 6_000L, false);

        assertEquals(work, evaluation.bestGoalId());
        assertEquals(42.0f, evaluation.bestScore());
        assertEquals(2, evaluation.candidates().size());
        assertTrue(evaluation.candidates().get(0).selected());
        assertFalse(evaluation.candidates().get(1).selected());
        assertEquals("Work is worthwhile", evaluation.candidates().get(0).explanation());
    }

    @Test
    void decayedCuriosityCanSelectAnExecutableExplorationGoal() {
        AgentState agent = new AgentState(ActorId.random());
        agent.configureNeed(NeedId.EXPLORE, new NeedState(1.0f, 40.0f, 1.0f, true, 20.0f));

        GoalEvaluation evaluation = new AgentDecisionEngine().evaluate(agent, 6_000L, false);

        assertEquals(GoalId.EXPLORE, evaluation.bestGoalId());
        assertTrue(evaluation.bestScore() > 5.0f);
        assertTrue(evaluation.candidates().stream()
                .anyMatch(candidate -> candidate.goalId().equals(GoalId.EXPLORE) && candidate.selected()));
    }

    @Test
    void candidateEvidenceIsImmutable() {
        GoalEvaluation evaluation = new AgentDecisionEngine(List.of(scorer(
                GoalId.of("goal_test"), 10.0f, "test evidence")))
                .evaluate(new AgentState(ActorId.random()), 0L, false);

        assertThrows(UnsupportedOperationException.class,
                () -> evaluation.candidates().clear());
    }

    private static GoalScorer scorer(GoalId id, float value, String explanation) {
        return new GoalScorer() {
            @Override public GoalId goalId() { return id; }
            @Override public float score(AgentState agent, GoalScoringContext context) { return value; }
            @Override public String explain(AgentState agent, GoalScoringContext context, float score) {
                return explanation;
            }
        };
    }
}
