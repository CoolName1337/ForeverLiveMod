package foreverlive.modid.application.action;

import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AgentActionDispatcherTest {
    @Test
    void dispatchesAndCompletesAnActionThroughItsRegisteredPort() {
        AgentActionDispatcher dispatcher = new AgentActionDispatcher();
        FakePort port = new FakePort();
        dispatcher.register(ActionType.WOODCUT, port);
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);

        assertTrue(dispatcher.start(action, 10L, "Accepted woodcutting offer"));
        assertEquals(AgentAction.Status.RUNNING, action.status());
        dispatcher.tick(action, 15L);
        dispatcher.complete(action, 20L, "Logs were harvested");

        assertEquals(1, port.starts);
        assertEquals(1, port.ticks);
        assertEquals(AgentAction.Status.COMPLETED, action.status());
    }

    @Test
    void refusesActionsWithoutAnAvailableExecutor() {
        AgentActionDispatcher dispatcher = new AgentActionDispatcher();
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);

        assertFalse(dispatcher.start(action, 10L, "No executor"));
        assertEquals(AgentAction.Status.REQUESTED, action.status());
    }

    @Test
    void runningActionCanExposeItsSelectedTargetInTheExecutionTrace() {
        AgentActionDispatcher dispatcher = new AgentActionDispatcher();
        dispatcher.register(ActionType.WOODCUT, new FakePort());
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);

        assertTrue(dispatcher.start(action, 10L, "Gather wood"));
        action.updateExplanation("Travelling to the remembered oak at 12, 64, -4");

        assertEquals("Travelling to the remembered oak at 12, 64, -4", action.explanation());
    }

    @Test
    void cancellationStopsTheExecutorAndTerminatesTheAction() {
        AgentActionDispatcher dispatcher = new AgentActionDispatcher();
        FakePort port = new FakePort();
        dispatcher.register(ActionType.WOODCUT, port);
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);

        assertTrue(dispatcher.start(action, 10L, "Start action"));
        dispatcher.cancel(action, 12L, "A higher-priority goal replaced it");

        assertEquals(AgentAction.Status.CANCELLED, action.status());
        assertEquals(1, port.stops);
    }

    @Test
    void convertsExecutorStartFailureIntoFailedActionWithoutThrowing() {
        AgentActionDispatcher dispatcher = new AgentActionDispatcher();
        FakePort port = new FakePort();
        port.failOnStart = true;
        dispatcher.register(ActionType.WOODCUT, port);
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);

        assertFalse(dispatcher.start(action, 10L, "Start action"));
        assertEquals(AgentAction.Status.FAILED, action.status());
        assertTrue(action.explanation().contains("simulated start failure"));
        assertEquals(1, port.stops);
    }

    @Test
    void convertsExecutorTickFailureIntoFailedActionWithoutThrowing() {
        AgentActionDispatcher dispatcher = new AgentActionDispatcher();
        FakePort port = new FakePort();
        dispatcher.register(ActionType.WOODCUT, port);
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);

        assertTrue(dispatcher.start(action, 10L, "Start action"));
        port.failOnTick = true;
        assertDoesNotThrow(() -> dispatcher.tick(action, 11L));
        assertEquals(AgentAction.Status.FAILED, action.status());
        assertTrue(action.explanation().contains("simulated tick failure"));
        assertEquals(1, port.stops);
    }

    private static final class FakePort implements AgentActionPort {
        int starts;
        int ticks;
        int stops;
        boolean failOnStart;
        boolean failOnTick;
        @Override public boolean canExecute(AgentAction action) { return true; }
        @Override public void start(AgentAction action) {
            starts++;
            if (failOnStart) throw new IllegalStateException("simulated start failure");
        }
        @Override public void tick(AgentAction action) {
            ticks++;
            if (failOnTick) throw new IllegalStateException("simulated tick failure");
        }
        @Override public void stop(AgentAction action, String reason) { stops++; }
    }
}
