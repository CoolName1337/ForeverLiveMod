package foreverlive.modid.domain.action;

import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AgentActionTest {
    @Test
    void actionMustFollowRequestedRunningCompletedLifecycle() {
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);

        assertEquals(AgentAction.Status.REQUESTED, action.status());
        action.start(10L, "Contract accepted; execution adapter started woodcutting");
        assertEquals(AgentAction.Status.RUNNING, action.status());
        action.complete(25L, "Logs were harvested and stored");
        assertEquals(AgentAction.Status.COMPLETED, action.status());
        assertEquals(25L, action.finishedAt());
        assertThrows(IllegalStateException.class,
                () -> action.fail(26L, "Cannot finish twice"));
    }

    @Test
    void physicalActionParametersAreImmutableAndTypedSafely() {
        var parameters = java.util.Map.of("x", "12", "y", "64", "z", "-4", "speed", "1.25");
        AgentAction action = new AgentAction(ActorId.random(), ActionType.MOVE_TO, null, parameters);

        assertEquals(12, action.intParameter("x", 0));
        assertEquals(64, action.intParameter("y", 0));
        assertEquals(-4, action.intParameter("z", 0));
        assertEquals(1.25, action.doubleParameter("speed", 1.0));
        assertEquals(7, action.intParameter("missing", 7));
        assertThrows(UnsupportedOperationException.class, () -> action.parameters().put("x", "0"));
    }

    @Test
    void actionCannotCompleteBeforeItStarts() {
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);
        assertThrows(IllegalStateException.class, () -> action.complete(1L, "premature"));
    }
}
