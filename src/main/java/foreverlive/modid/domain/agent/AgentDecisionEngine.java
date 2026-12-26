package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.social.RelationshipGraph;

import java.util.ArrayList;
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
            new SocialGoalScorer(),
            new NeedGoalScorer(NeedId.EXPLORE, GoalId.EXPLORE),
            new IdleGoalScorer()
    );

    private final List<GoalScorer> scorers;

    public AgentDecisionEngine() { this(DEFAULT_SCORERS); }

    public AgentDecisionEngine(List<GoalScorer> scorers) {
        this.scorers = List.copyOf(Objects.requireNonNull(scorers, "scorers"));
        if (this.scorers.isEmpty()) throw new IllegalArgumentException("at least one goal scorer is required");
    }

    public GoalEvaluation evaluate(AgentState agent, long timeOfDay, boolean recentlyHurt) {
        return evaluate(agent, timeOfDay, recentlyHurt, null);
    }

    public GoalEvaluation evaluate(
            AgentState agent, long timeOfDay, boolean recentlyHurt, RelationshipGraph relationships) {
        Objects.requireNonNull(agent, "agent");
        GoalScoringContext context = relationships == null
                ? new GoalScoringContext(timeOfDay, recentlyHurt)
                : new GoalScoringContext(timeOfDay, recentlyHurt, agent.id(), relationships);
        GoalId currentGoal = agent.activeGoal() == null ? null : agent.activeGoal().id();
        GoalId bestGoal = GoalId.IDLE;
        float bestScore = 0.0f;
        float currentScore = 0.0f;
        List<GoalCandidateEvaluation> evaluated = new ArrayList<>(scorers.size());

        for (GoalScorer scorer : scorers) {
            float rawScore = scorer.score(agent, context);
            float score = !Float.isFinite(rawScore) || rawScore < 0.0f ? 0.0f : rawScore;
            GoalId candidate = Objects.requireNonNull(scorer.goalId(), "scorer goalId");
            String explanation = Objects.requireNonNull(
                    scorer.explain(agent, context, score), "scorer explanation");
            if (candidate.equals(currentGoal)) currentScore = score;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = candidate;
            }
            String scorerId = scorer.getClass().getSimpleName();
            if (scorerId.isBlank()) scorerId = scorer.getClass().getName();
            evaluated.add(new GoalCandidateEvaluation(candidate, scorerId, score, false, explanation));
        }

        GoalId selectedGoal = bestGoal;
        List<GoalCandidateEvaluation> candidates = evaluated.stream()
                .map(candidate -> new GoalCandidateEvaluation(
                        candidate.goalId(), candidate.scorerId(), candidate.score(),
                        candidate.goalId().equals(selectedGoal), candidate.explanation()))
                .toList();
        return new GoalEvaluation(bestGoal, bestScore, currentScore, candidates);
    }
}
