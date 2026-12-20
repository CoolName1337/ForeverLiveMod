package foreverlive.modid.domain.observability;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.DecisionTrace;
import foreverlive.modid.domain.agent.GoalId;
import foreverlive.modid.domain.agent.GoalIntent;
import foreverlive.modid.domain.agent.NeedId;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SimulationObservabilityTest {
    @Test
    void readModelUpdatesIncrementallyAndJournalKeepsOnlyMeaningfulChanges() {
        ActorId actorId = ActorId.random();
        AgentState agent = new AgentState(actorId);
        NeedState hunger = new NeedState(2.0f, 30.0f, 1.0f, true, 80.0f);
        agent.configureNeed(NeedId.HUNGER, hunger);

        SimulationObservability observability = new SimulationObservability(16);
        observability.observeAgent(agent, "Marek", 100L);

        assertEquals(1, observability.readModel().size());
        assertEquals(1, observability.eventJournal().size());
        assertEquals(SimulationEventType.AGENT_REGISTERED,
                observability.eventJournal().readAfter(0L, 10).getFirst().type());

        hunger.setValue(60.0f);
        agent.setActiveGoal(new GoalIntent(GoalId.of("goal_work"), 42.0f, 120L));
        observability.observeAgent(agent, "Marek", 120L);

        AgentSimulationSnapshot snapshot = observability.readModel().find(actorId).orElseThrow();
        assertEquals(60.0f, snapshot.needs().get(NeedId.HUNGER).value());
        assertEquals(GoalId.of("goal_work"), snapshot.activeGoal());
        assertEquals(3, observability.eventJournal().size());
        assertEquals(SimulationEventType.GOAL_CHANGED,
                observability.eventJournal().readAfter(1L, 10).getFirst().type());
        assertEquals(SimulationEventType.NEED_CHANGED,
                observability.eventJournal().readAfter(2L, 10).getFirst().type());
    }

    @Test
    void eventJournalEvictsOldestEntriesAtItsConfiguredCapacity() {
        EventJournal journal = new EventJournal(2);
        ActorId actorId = ActorId.random();

        journal.append(1L, actorId, SimulationEventType.AGENT_REGISTERED, "agent", "registered");
        journal.append(2L, actorId, SimulationEventType.GOAL_CHANGED, "goal", "changed");
        journal.append(3L, actorId, SimulationEventType.DECISION_CHANGED, "decision", "selected");

        assertEquals(2, journal.size());
        assertEquals(3L, journal.latestSequence());
        assertEquals(2L, journal.readAfter(0L, 10).getFirst().sequence());
        assertEquals(1, journal.readAfter(2L, 10).size());
    }

    @Test
    void readModelReturnsImmutableCollections() {
        SimulationReadModel readModel = new SimulationReadModel();
        AgentState agent = new AgentState(ActorId.random());
        SimulationObservability observability = new SimulationObservability(4);
        observability.observeAgent(agent, "Agent", 0L);
        readModel.upsert(observability.readModel().agents().getFirst());

        assertThrows(UnsupportedOperationException.class, () -> readModel.agents().clear());
    }

    @Test
    void decisionScoresRefreshReadModelWithoutFloodingTheEventJournal() {
        ActorId actorId = ActorId.random();
        AgentState agent = new AgentState(actorId);
        GoalId work = GoalId.of("goal_work");
        agent.setActiveGoal(new GoalIntent(work, 20.0f, 10L));
        SimulationObservability observability = new SimulationObservability(16);
        observability.observeAgent(agent, "Marek", 10L);

        DecisionTrace first = new DecisionTrace(20L, work, work, work,
                50.0f, 50.0f, DecisionTrace.Outcome.ALREADY_ACTIVE,
                java.util.List.of(), "Work remains the active intention");
        observability.recordDecision(agent, "Marek", first);
        int eventsAfterFirstDecision = observability.eventJournal().size();

        DecisionTrace refreshed = new DecisionTrace(25L, work, work, work,
                54.0f, 54.0f, DecisionTrace.Outcome.ALREADY_ACTIVE,
                java.util.List.of(), "Work remains the active intention");
        observability.recordDecision(agent, "Marek", refreshed);

        assertEquals(eventsAfterFirstDecision, observability.eventJournal().size());
        assertEquals(54.0f, observability.readModel().find(actorId).orElseThrow()
                .latestDecision().preferredScore());
    }

    @Test
    void removingAnAgentClearsItsLiveSnapshotAndAddsAnEvent() {
        ActorId actorId = ActorId.random();
        AgentState agent = new AgentState(actorId);
        SimulationObservability observability = new SimulationObservability(8);
        observability.observeAgent(agent, "Marek", 10L);

        observability.removeAgent(actorId, 20L);

        assertTrue(observability.readModel().find(actorId).isEmpty());
        assertEquals(SimulationEventType.AGENT_REMOVED,
                observability.eventJournal().readAfter(1L, 10).getFirst().type());
    }

    @Test
    void deathRemovesTheAgentAndJournalsADeathSpecificEvent() {
        ActorId actorId = ActorId.random();
        SimulationObservability observability = new SimulationObservability(8);
        observability.observeAgent(new AgentState(actorId), "Marek", 10L);

        observability.removeAgent(actorId, 20L, true);

        assertTrue(observability.readModel().find(actorId).isEmpty());
        assertEquals(SimulationEventType.AGENT_DIED,
                observability.eventJournal().readAfter(1L, 10).getFirst().type());
    }

    @Test
    void economicInventoryChangesArePublishedAndJournaled() {
        ActorId actorId = ActorId.random();
        AgentState agent = new AgentState(actorId);
        ResourceId logs = new ResourceId("minecraft:oak_log");
        SimulationObservability observability = new SimulationObservability(8);

        observability.observeAgent(agent, "Marek", 10L,
                new ResourceSnapshot(1L, ResourceBundle.of(java.util.Map.of(logs, 12L))));
        assertEquals(12L, observability.readModel().find(actorId).orElseThrow()
                .resources().orElseThrow().amountOf(logs));

        observability.observeAgent(agent, "Marek", 20L,
                new ResourceSnapshot(2L, ResourceBundle.of(java.util.Map.of(logs, 7L))));

        assertEquals(7L, observability.readModel().find(actorId).orElseThrow()
                .resources().orElseThrow().amountOf(logs));
        assertEquals(SimulationEventType.RESOURCE_CHANGED,
                observability.eventJournal().readAfter(1L, 10).getFirst().type());
    }

    @Test
    void journalSignalsWhenAClientCursorHasExpired() {
        EventJournal journal = new EventJournal(2);
        ActorId actorId = ActorId.random();
        journal.append(1L, actorId, SimulationEventType.AGENT_REGISTERED, "agent", "registered");
        journal.append(2L, actorId, SimulationEventType.GOAL_CHANGED, "goal", "changed");
        journal.append(3L, actorId, SimulationEventType.DECISION_CHANGED, "decision", "selected");

        assertTrue(journal.hasGapAfter(0L));
        assertFalse(journal.hasGapAfter(1L));
        assertEquals(2L, journal.oldestSequence());
    }
}
