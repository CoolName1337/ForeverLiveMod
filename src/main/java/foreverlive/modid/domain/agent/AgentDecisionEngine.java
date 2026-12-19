package foreverlive.modid.domain.agent;

import java.util.List;
import java.util.Objects;

/** Utility-based goal selection composed from independent, focused scoring policies. */
public final class AgentDecisionEngine {
    private static final List<GoalScorer> DEFAULT_SCORERS = List.of(
                new NeedGoalScorer(NeedId.HUNGER, GoalId.EAT),
                new NeedGoalScorer(NeedId.THIRST, GoalId.DRINK),
                new SleepGoalScorer(),
                new NeedGoalScorer(NeedId.POOP, GoalId.RESTROOM),
                new SafetyGoalScorer(),
                new NeedGoalScorer(NeedId.SOCIAL, GoalId.SOCIALIZE),
                new NeedGoalScorer(NeedId.EXPLORE, GoalId.EXPLORE),
                new WorkGoalScorer(),
                new IdleGoalScorer()
    );

    private final List<GoalScorer> scorers;

    public AgentDecisionEngine() {
        this(DEFAULT_SCORERS);
    }

    public AgentDecisionEngine(List<GoalScorer> scorers) {
        this.scorers = List.copyOf(Objects.requireNonNull(scorers, "scorers"));
        if (this.scorers.isEmpty()) throw new IllegalArgumentException("at least one goal scorer is required");
    }

    public GoalEvaluation evaluate(AgentState agent, long timeOfDay, boolean recentlyHurt) {
        return evaluate(agent, timeOfDay, recentlyHurt, 0.0f);
    }

    public GoalEvaluation evaluate(AgentState agent, long timeOfDay, boolean recentlyHurt,
                                   float workOpportunityUtility) {
        Objects.requireNonNull(agent, "agent");
        GoalScoringContext context = new GoalScoringContext(timeOfDay, recentlyHurt, workOpportunityUtility);
        GoalId currentGoal = agent.activeGoal() == null ? null : agent.activeGoal().id();
        GoalId bestGoal = GoalId.IDLE;
        float bestScore = 0.0f;
        float currentScore = 0.0f;

        for (GoalScorer scorer : scorers) {
            float score = scorer.score(agent, context);
            if (!Float.isFinite(score) || score < 0.0f) score = 0.0f;
            GoalId candidate = Objects.requireNonNull(scorer.goalId(), "scorer goalId");
            if (candidate.equals(currentGoal)) currentScore = score;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = candidate;
            }
        }
        return new GoalEvaluation(bestGoal, bestScore, currentScore);
    }
}
