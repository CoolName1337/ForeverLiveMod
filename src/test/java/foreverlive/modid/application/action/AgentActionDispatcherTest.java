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

    private static final class FakePort implements AgentActionPort {
        int starts;
        int ticks;
        @Override public boolean canExecute(AgentAction action) { return true; }
        @Override public void start(AgentAction action) { starts++; }
        @Override public void tick(AgentAction action) { ticks++; }
        @Override public void stop(AgentAction action, String reason) { }
    }
}
