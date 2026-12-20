package foreverlive.modid.domain.agent;

import java.util.Objects;

/** Explicit mapping from a need to the goal that can satisfy it. */
public final class NeedGoalScorer implements GoalScorer {
    private final NeedId needId;
    private final GoalId goalId;

    public NeedGoalScorer(NeedId needId, GoalId goalId) {
        this.needId = Objects.requireNonNull(needId, "needId");
        this.goalId = Objects.requireNonNull(goalId, "goalId");
    }

    @Override public GoalId goalId() { return goalId; }

    @Override
    public float score(AgentState agent, GoalScoringContext context) {
        NeedState need = agent.getNeed(needId);
        return need == null ? 0.0f : need.getScore();
    }

    @Override
    public String explain(AgentState agent, GoalScoringContext context, float score) {
        NeedState need = agent.getNeed(needId);
        if (need == null) return "Need " + needId + " has no state; candidate is unavailable";
        float deficit = 100.0f - need.getValue();
        if (deficit < need.getThreshold()) {
            return "Need " + needId + " deficit " + deficit
                    + " is below activation threshold " + need.getThreshold();
        }
        return "Need " + needId + " deficit " + deficit + " × priority "
                + need.getPriority() + " produced score " + score;
    }
}
