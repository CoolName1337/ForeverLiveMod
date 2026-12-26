package foreverlive.modid.domain.observability;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.DecisionTrace;
import foreverlive.modid.domain.agent.GoalId;
import foreverlive.modid.domain.agent.NeedId;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Per-simulation observability facade. It receives changes from the simulation
 * and maintains query data; it never schedules, scores, or mutates agents.
 */
public final class SimulationObservability {
    private static final float SIGNIFICANT_NEED_DELTA = 5.0f;

    private final SimulationReadModel readModel = new SimulationReadModel();
    private final EventJournal eventJournal;

    public SimulationObservability(int eventCapacity) {
        eventJournal = new EventJournal(eventCapacity);
    }

    public SimulationReadModel readModel() { return readModel; }
    public EventJournal eventJournal() { return eventJournal; }

    /** Publish the agent's current domain state. Call on registration and meaningful state updates. */
    public void observeAgent(AgentState agent, String displayName, long gameTime) {
        observeAgent(agent, displayName, gameTime, null);
    }

    /** Publish agent state and an optional economic snapshot supplied by its inventory adapter. */
    public void observeAgent(
            AgentState agent, String displayName, long gameTime, ResourceSnapshot resourceSnapshot) {
        Objects.requireNonNull(agent, "agent");
        ActorId actorId = agent.id();
        AgentSimulationSnapshot previous = readModel.find(actorId).orElse(null);
        Map<NeedId, AgentNeedSnapshot> needs = new LinkedHashMap<>();
        agent.needs().forEach((id, need) -> needs.put(id, snapshot(need)));
        GoalId activeGoal = agent.activeGoal() == null ? GoalId.IDLE : agent.activeGoal().id();
        DecisionTrace latestDecision = previous == null ? null : previous.latestDecision();
        Optional<ResourceSnapshot> resources = resourceSnapshot != null
                ? Optional.of(resourceSnapshot)
                : previous == null ? Optional.empty() : previous.resources();

        AgentSimulationSnapshot current = new AgentSimulationSnapshot(
                actorId, displayName, needs, activeGoal, latestDecision, resources, gameTime);
        readModel.upsert(current);

        if (previous == null) {
            eventJournal.append(gameTime, actorId, SimulationEventType.AGENT_REGISTERED,
                    "agent", "Agent registered in the simulation read model");
            return;
        }

        if (!previous.activeGoal().equals(activeGoal)) {
            eventJournal.append(gameTime, actorId, SimulationEventType.GOAL_CHANGED,
                    "active_goal", "Active goal changed from " + previous.activeGoal() + " to " + activeGoal);
        }

        long previousResourceRevision = previous.resources().map(ResourceSnapshot::revision).orElse(-1L);
        long currentResourceRevision = resources.map(ResourceSnapshot::revision).orElse(-1L);
        if (currentResourceRevision >= 0L && currentResourceRevision != previousResourceRevision) {
            eventJournal.append(gameTime, actorId, SimulationEventType.RESOURCE_CHANGED,
                    "inventory", "Inventory revision changed to " + currentResourceRevision
                            + "; contents: " + resources.orElseThrow().contents());
        }

        for (Map.Entry<NeedId, AgentNeedSnapshot> entry : needs.entrySet()) {
            AgentNeedSnapshot before = previous.needs().get(entry.getKey());
            AgentNeedSnapshot after = entry.getValue();
            if (before == null) continue;
            float delta = after.value() - before.value();
            float activationBoundary = 100.0f - after.threshold();
            boolean crossedActivationBoundary =
                    (before.value() > activationBoundary && after.value() <= activationBoundary)
                    || (before.value() <= activationBoundary && after.value() > activationBoundary);
            if (Math.abs(delta) >= SIGNIFICANT_NEED_DELTA || crossedActivationBoundary) {
                eventJournal.append(gameTime, actorId, SimulationEventType.NEED_CHANGED,
                        entry.getKey().value(),
                        entry.getKey() + " changed from " + before.value() + " to " + after.value());
            }
        }
    }

    /** Remove an unloaded runtime agent from this world's live read model. */
    public void removeAgent(ActorId actorId, long gameTime) {
        removeAgent(actorId, gameTime, false);
    }

    /** Remove a live agent and preserve the reason so the dashboard can distinguish death from unload. */
    public void removeAgent(ActorId actorId, long gameTime, boolean died) {
        Objects.requireNonNull(actorId, "actorId");
        if (readModel.remove(actorId)) {
            SimulationEventType type = died ? SimulationEventType.AGENT_DIED : SimulationEventType.AGENT_REMOVED;
            eventJournal.append(gameTime, actorId, type, "agent",
                    died ? "Agent died and was removed from the live simulation read model"
                            : "Agent removed from the loaded-world simulation read model");
        }
    }

    /** Update the latest decision every arbitration, but journal only meaningful decision transitions. */
    public void recordDecision(AgentState agent, String displayName, DecisionTrace trace) {
        Objects.requireNonNull(agent, "agent");
        Objects.requireNonNull(trace, "trace");
        observeAgent(agent, displayName, trace.gameTime());

        ActorId actorId = agent.id();
        AgentSimulationSnapshot previous = readModel.find(actorId).orElseThrow();
        DecisionTrace before = previous.latestDecision();
        AgentSimulationSnapshot updated = new AgentSimulationSnapshot(
                previous.actorId(), previous.displayName(), previous.needs(),
                trace.activeGoalAfterDecision(), trace, previous.resources(), trace.gameTime());
        readModel.upsert(updated);

        boolean meaningfulChange = before == null
                || !before.preferredGoal().equals(trace.preferredGoal())
                || !before.activeGoalAfterDecision().equals(trace.activeGoalAfterDecision())
                || before.outcome() != trace.outcome();
        if (meaningfulChange) {
            eventJournal.append(trace.gameTime(), actorId, SimulationEventType.DECISION_CHANGED,
                    "decision", trace.preferredGoal() + " -> " + trace.activeGoalAfterDecision()
                            + " (" + trace.outcome() + ")");
        }
    }

    private static AgentNeedSnapshot snapshot(NeedState need) {
        return new AgentNeedSnapshot(need.getValue(), need.getPriority(), need.getThreshold());
    }
}
