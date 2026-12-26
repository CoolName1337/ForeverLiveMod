package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.social.RelationshipType;
import foreverlive.modid.domain.social.SocialRelation;

import java.util.List;

/** Scores social motivation using the agent's actual outgoing social evidence. */
public final class SocialGoalScorer implements GoalScorer {
    private static final float MIN_FACTOR = 0.5f;
    private static final float MAX_FACTOR = 1.5f;

    @Override public GoalId goalId() { return GoalId.SOCIALIZE; }

    @Override
    public float score(AgentState agent, GoalScoringContext context) {
        NeedState need = agent.getNeed(NeedId.SOCIAL);
        if (need == null) return 0.0f;
        float base = need.getScore();
        if (!context.hasSocialContext() || base <= 0.0f) return base;

        List<SocialRelation> relations = context.relationships().outgoingFrom(context.actorId());
        if (relations.isEmpty()) return base;

        float signal = 0.0f;
        for (SocialRelation relation : relations) {
            float weight = switch (relation.type()) {
                case TRUST, AFFECTION, RESPECT -> 1.0f;
                case FAMILIARITY -> 0.2f;
                case FEAR, HOSTILITY, RIVALRY -> -1.0f;
                case KINSHIP -> 0.75f;
                case DEBT, OBLIGATION -> 0.25f;
            };
            signal += relation.strength() * weight;
        }
        float factor = Math.clamp(1.0f + signal / relations.size() / 200.0f,
                MIN_FACTOR, MAX_FACTOR);
        return base * factor;
    }

    @Override
    public String explain(AgentState agent, GoalScoringContext context, float score) {
        NeedState need = agent.getNeed(NeedId.SOCIAL);
        if (need == null) return "Social need has no state; social goal is unavailable";
        if (!context.hasSocialContext()) {
            return "Social need score " + need.getScore() + "; no relationship context was supplied";
        }
        int edges = context.relationships().outgoingFrom(context.actorId()).size();
        return "Social need score " + need.getScore() + " adjusted by "
                + edges + " outgoing relationship edges; resulting score " + score;
    }
}
