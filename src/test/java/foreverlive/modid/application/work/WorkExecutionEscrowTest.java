package foreverlive.modid.application.work;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.economy.resource.ResourceStore;
import foreverlive.modid.domain.economy.work.WorkOffer;
import foreverlive.modid.domain.economy.work.WorkOfferBoard;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluator;
import foreverlive.modid.domain.economy.work.WorkOfferId;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.RelationshipGraph;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkExecutionEscrowTest {
    private static final ResourceId LOG = new ResourceId("minecraft:oak_log");
    private static final ResourceId COIN = new ResourceId("forever_live:coin");

    @Test
    void backedAcceptanceReservesInputsAndPaymentThenPaysOnlyAfterCompletion() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        MemoryStore workerStore = new MemoryStore(Map.of(LOG, 3L));
        MemoryStore issuerStore = new MemoryStore(Map.of(COIN, 5L));
        WorkOffer offer = offer(issuer, ResourceBundle.of(Map.of(LOG, 2L)), ResourceBundle.of(Map.of(COIN, 5L)));
        WorkExecutionService service = service(offer);

        WorkAssignment assignment = service.acceptBacked(new AgentState(worker), offer,
                workerStore, issuerStore, 10L).orElseThrow();

        assertEquals(1L, workerStore.snapshot().contents().amountOf(LOG));
        assertEquals(0L, issuerStore.snapshot().contents().amountOf(COIN));
        assertEquals(0L, workerStore.snapshot().contents().amountOf(COIN));

        AgentActionDispatcher runtime = runtime();
        assertTrue(service.start(assignment, runtime, 11L));
        runtime.complete(assignment.action(), 20L, "Harvested logs");
        service.complete(assignment, 20L, "Harvested logs", new RelationshipGraph());

        assertEquals(5L, workerStore.snapshot().contents().amountOf(COIN));
        assertEquals("COMPLETED", assignment.contract().status().name());
        assertTrue(assignment.escrow().isSettled());
    }

    @Test
    void failedWorkReturnsEscrowedRewardToIssuer() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        MemoryStore workerStore = new MemoryStore(Map.of());
        MemoryStore issuerStore = new MemoryStore(Map.of(COIN, 2L));
        WorkOffer offer = offer(issuer, ResourceBundle.empty(), ResourceBundle.of(Map.of(COIN, 2L)));
        WorkExecutionService service = service(offer);
        WorkAssignment assignment = service.acceptBacked(new AgentState(worker), offer,
                workerStore, issuerStore, 1L).orElseThrow();

        assertTrue(service.start(assignment, runtime(), 2L));
        assignment.action().fail(3L, "Target disappeared");
        service.fail(assignment, 3L, "Target disappeared");

        assertEquals(2L, issuerStore.snapshot().contents().amountOf(COIN));
        assertEquals("FAILED", assignment.contract().status().name());
        assertTrue(assignment.escrow().isRefunded());
    }

    @Test
    void offerCannotBeAcceptedWhenIssuerCannotFundReward() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        MemoryStore workerStore = new MemoryStore(Map.of(LOG, 4L));
        MemoryStore issuerStore = new MemoryStore(Map.of());
        WorkOffer offer = offer(issuer, ResourceBundle.of(Map.of(LOG, 2L)),
                ResourceBundle.of(Map.of(COIN, 1L)));
        WorkExecutionService service = service(offer);

        assertTrue(service.acceptBacked(new AgentState(worker), offer, workerStore, issuerStore, 1L).isEmpty());
        assertEquals(4L, workerStore.snapshot().contents().amountOf(LOG));
        assertTrue(serviceBoardUnused(offer));
    }

    private static WorkOffer offer(ActorId issuer, ResourceBundle materials, ResourceBundle reward) {
        return new WorkOffer(WorkOfferId.random(), issuer, "action_woodcut", "Gather wood",
                "Harvest nearby logs", materials, reward, 0L, 1_000L);
    }

    private static WorkExecutionService service(WorkOffer offer) {
        WorkOfferBoard board = new WorkOfferBoard();
        board.post(offer, 0L);
        return new WorkExecutionService(board, new WorkOfferEvaluator());
    }

    private static boolean serviceBoardUnused(WorkOffer offer) {
        WorkOfferBoard board = new WorkOfferBoard();
        board.post(offer, 0L);
        return board.openOffers(1L).size() == 1;
    }

    private static AgentActionDispatcher runtime() {
        AgentActionDispatcher dispatcher = new AgentActionDispatcher();
        dispatcher.register(ActionType.WOODCUT, new AgentActionPort() {
            @Override public boolean canExecute(AgentAction action) { return true; }
            @Override public void start(AgentAction action) { }
            @Override public void tick(AgentAction action) { }
            @Override public void stop(AgentAction action, String reason) { }
        });
        return dispatcher;
    }

    private static final class MemoryStore implements ResourceStore {
        private final Map<ResourceId, Long> amounts = new LinkedHashMap<>();
        private long revision;

        private MemoryStore(Map<ResourceId, Long> initial) { amounts.putAll(initial); }

        @Override public ResourceSnapshot snapshot() {
            return new ResourceSnapshot(revision, amounts.isEmpty() ? ResourceBundle.empty() : ResourceBundle.of(amounts));
        }

        @Override public boolean tryConsume(ResourceBundle cost) {
            if (!snapshot().contains(cost)) return false;
            cost.amounts().forEach((id, amount) -> {
                long remaining = amounts.get(id) - amount;
                if (remaining == 0L) amounts.remove(id);
                else amounts.put(id, remaining);
            });
            revision++;
            return true;
        }

        @Override public boolean tryStore(ResourceBundle goods) {
            goods.amounts().forEach((id, amount) -> amounts.merge(id, amount, Math::addExact));
            revision++;
            return true;
        }
    }
}
