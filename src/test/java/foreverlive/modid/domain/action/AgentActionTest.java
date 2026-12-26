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
    void actionCannotCompleteBeforeItStarts() {
        AgentAction action = new AgentAction(ActorId.random(), ActionType.WOODCUT, null);
        assertThrows(IllegalStateException.class, () -> action.complete(1L, "premature"));
    }
}
