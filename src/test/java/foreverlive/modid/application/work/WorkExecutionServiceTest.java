package foreverlive.modid.application.work;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionRuntime;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.economy.work.WorkOffer;
import foreverlive.modid.domain.economy.work.WorkOfferBoard;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluator;
import foreverlive.modid.domain.economy.work.WorkOfferId;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.RelationshipGraph;
import foreverlive.modid.domain.social.RelationshipType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkExecutionServiceTest {
    @Test
    void acceptedOfferCreatesContractAndActionAndCompletionRecordsCooperation() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        AgentState agent = new AgentState(worker);
        WorkOffer offer = new WorkOffer(WorkOfferId.random(), issuer, "action_woodcut",
                "Gather wood", "Harvest nearby logs", ResourceBundle.empty(),
                ResourceBundle.of(Map.of(new ResourceId("forever_live:coin"), 5L)), 0L, 1_000L);
        WorkOfferBoard board = new WorkOfferBoard();
        board.post(offer, 0L);
        WorkExecutionService service = new WorkExecutionService(board, new WorkOfferEvaluator());
        ResourceSnapshot resources = new ResourceSnapshot(0L, ResourceBundle.empty());
        WorkAssignment assignment = service.accept(agent, offer, resources, 10L).orElseThrow();

        assertEquals(assignment.contract().id(), assignment.action().contractId());
        assertEquals(worker, assignment.action().actorId());

        AgentActionDispatcher dispatcher = new AgentActionDispatcher();
        dispatcher.register(ActionType.WOODCUT, new FakePort());
        assertTrue(service.start(assignment, dispatcher, 11L));
        dispatcher.complete(assignment.action(), 25L, "Wood delivered");
        RelationshipGraph graph = new RelationshipGraph();
        service.complete(assignment, 25L, "Wood delivered", graph);

        assertEquals("COMPLETED", assignment.contract().status().name());
        assertEquals("Wood delivered", assignment.contract().outcome());
        assertEquals("COMPLETED", assignment.action().status().name());
        assertEquals(5.0f, graph.find(issuer, worker, RelationshipType.TRUST).orElseThrow().strength());
        assertEquals(3.0f, graph.find(issuer, worker, RelationshipType.RESPECT).orElseThrow().strength());
    }

    @Test
    void missingExecutorFailsTheContractInsteadOfLeavingItActive() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        WorkOffer offer = new WorkOffer(WorkOfferId.random(), issuer, "action_unknown",
                "Unknown task", "No platform adapter exists", ResourceBundle.empty(),
                ResourceBundle.of(Map.of(new ResourceId("forever_live:coin"), 1L)), 0L, 100L);
        WorkOfferBoard board = new WorkOfferBoard();
        board.post(offer, 0L);
        WorkExecutionService service = new WorkExecutionService(board, new WorkOfferEvaluator());
        WorkAssignment assignment = service.accept(new AgentState(worker), offer,
                new ResourceSnapshot(0L, ResourceBundle.empty()), 1L).orElseThrow();

        assertFalse(service.start(assignment, new AgentActionDispatcher(), 2L));
        assertEquals("FAILED", assignment.contract().status().name());
        assertEquals(AgentAction.Status.FAILED, assignment.action().status());
    }

    @Test
    void immediateRuntimeFailureFailsContractWithoutRejectingFailedAction() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        WorkOffer offer = new WorkOffer(WorkOfferId.random(), issuer, "action_woodcut",
                "Cut wood", "Gather a log", ResourceBundle.empty(),
                ResourceBundle.of(Map.of(new ResourceId("forever_live:coin"), 1L)), 0L, 100L);
        WorkOfferBoard board = new WorkOfferBoard();
        board.post(offer, 0L);
        WorkExecutionService service = new WorkExecutionService(board, new WorkOfferEvaluator());
        WorkAssignment assignment = service.accept(new AgentState(worker), offer,
                new ResourceSnapshot(0L, ResourceBundle.empty()), 1L).orElseThrow();

        AgentActionRuntime failingRuntime = new AgentActionRuntime() {
            @Override public boolean start(AgentAction action, long now, String reason) {
                action.start(now, reason);
                action.fail(now, "No reachable target");
                return false;
            }
            @Override public void tick(AgentAction action, long now) { }
            @Override public void cancel(AgentAction action, long now, String reason) { }
        };

        assertFalse(service.start(assignment, failingRuntime, 2L));
        assertEquals(AgentAction.Status.FAILED, assignment.action().status());
        assertEquals("FAILED", assignment.contract().status().name());
        assertEquals("No reachable target", assignment.contract().outcome());
    }

    private static final class FakePort implements AgentActionPort {
        @Override public boolean canExecute(AgentAction action) { return true; }
        @Override public void start(AgentAction action) { }
        @Override public void tick(AgentAction action) { }
        @Override public void stop(AgentAction action, String reason) { }
    }
}
