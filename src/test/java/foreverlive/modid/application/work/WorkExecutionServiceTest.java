package foreverlive.modid.application.work;

import foreverlive.modid.domain.agent.AgentState;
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

        assignment.action().start(11L, "Executor started");
        assignment.action().complete(25L, "Wood delivered");
        RelationshipGraph graph = new RelationshipGraph();
        service.complete(assignment, 25L, "Wood delivered", graph);

        assertEquals("COMPLETED", assignment.contract().status().name());
        assertEquals("COMPLETED", assignment.action().status().name());
        assertEquals(5.0f, graph.find(issuer, worker, RelationshipType.TRUST).orElseThrow().strength());
        assertEquals(3.0f, graph.find(issuer, worker, RelationshipType.RESPECT).orElseThrow().strength());
    }
}
