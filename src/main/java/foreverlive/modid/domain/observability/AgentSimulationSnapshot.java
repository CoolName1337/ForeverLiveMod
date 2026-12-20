package foreverlive.modid.domain.observability;

import foreverlive.modid.domain.agent.DecisionTrace;
import foreverlive.modid.domain.agent.GoalId;
import foreverlive.modid.domain.agent.NeedId;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Immutable query model; it contains no live agent or Minecraft runtime references. */
public record AgentSimulationSnapshot(
        ActorId actorId,
        String displayName,
        Map<NeedId, AgentNeedSnapshot> needs,
        GoalId activeGoal,
        DecisionTrace latestDecision,
        Optional<ResourceSnapshot> resources,
        long observedAtGameTime
) {
    public AgentSimulationSnapshot {
        Objects.requireNonNull(actorId, "actorId");
        displayName = Objects.requireNonNull(displayName, "displayName").trim();
        if (displayName.isEmpty()) displayName = actorId.toString();
        needs = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(needs, "needs")));
        Objects.requireNonNull(activeGoal, "activeGoal");
        resources = Objects.requireNonNull(resources, "resources");
        observedAtGameTime = Math.max(0L, observedAtGameTime);
    }

    /** Source-compatible constructor for snapshots without an economic projection. */
    public AgentSimulationSnapshot(
            ActorId actorId,
            String displayName,
            Map<NeedId, AgentNeedSnapshot> needs,
            GoalId activeGoal,
            DecisionTrace latestDecision,
            long observedAtGameTime
    ) {
        this(actorId, displayName, needs, activeGoal, latestDecision, Optional.empty(), observedAtGameTime);
    }
}
