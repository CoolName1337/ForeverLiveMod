package foreverlive.modid.domain.observability;

import foreverlive.modid.domain.agent.DecisionTrace;
import foreverlive.modid.domain.agent.GoalId;
import foreverlive.modid.domain.agent.NeedId;
import foreverlive.modid.domain.shared.ActorId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Immutable query model; it contains no live agent or Minecraft runtime references. */
public record AgentSimulationSnapshot(
        ActorId actorId,
        String displayName,
        Map<NeedId, AgentNeedSnapshot> needs,
        GoalId activeGoal,
        DecisionTrace latestDecision,
        long observedAtGameTime
) {
    public AgentSimulationSnapshot {
        Objects.requireNonNull(actorId, "actorId");
        displayName = Objects.requireNonNull(displayName, "displayName").trim();
        if (displayName.isEmpty()) displayName = actorId.toString();
        needs = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(needs, "needs")));
        Objects.requireNonNull(activeGoal, "activeGoal");
        observedAtGameTime = Math.max(0L, observedAtGameTime);
    }
}
