package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkOfferBoardTest {
    private static final ResourceId COIN = new ResourceId("foreverlive:coin");
    private static final ResourceId LOG = new ResourceId("minecraft:oak_log");

    private WorkOffer offer(ActorId issuer, long createdAt, long expiresAt) {
        return new WorkOffer(
                WorkOfferId.random(), issuer, "woodcutting", "Cut timber",
                "Collect logs for the store", ResourceBundle.empty(),
                ResourceBundle.of(java.util.Map.of(COIN, 5L)), createdAt, expiresAt);
    }

    @Test
    void acceptanceCreatesOneContractAndRemovesTheOffer() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = offer(issuer, 10L, 100L);
        board.post(offer, 10L);

        WorkContract contract = board.tryAccept(offer.id(), worker, 20L).orElseThrow();

        assertEquals(issuer, contract.issuerId());
        assertEquals(worker, contract.workerId());
        assertEquals(WorkContract.Status.ACTIVE, contract.status());
        assertTrue(board.openOffers(20L).isEmpty());
        assertEquals(1, board.contracts().size());
        assertTrue(board.tryAccept(offer.id(), ActorId.random(), 21L).isEmpty());
    }

    @Test
    void issuerCannotAcceptOwnOfferAndCannotWithdrawAnotherAgentsOffer() {
        ActorId issuer = ActorId.random();
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = offer(issuer, 0L, 50L);
        board.post(offer, 0L);

        assertTrue(board.tryAccept(offer.id(), issuer, 1L).isEmpty());
        assertFalse(board.withdraw(offer.id(), ActorId.random()));
        assertEquals(1, board.openOffers(1L).size());
        assertTrue(board.withdraw(offer.id(), issuer));
    }

    @Test
    void expiredOffersCannotBeAcceptedAndAreRemovedFromBoard() {
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = offer(ActorId.random(), 0L, 10L);
        board.post(offer, 0L);

        assertTrue(board.tryAccept(offer.id(), ActorId.random(), 10L).isEmpty());
        assertTrue(board.openOffers(10L).isEmpty());
    }

    @Test
    void onlyAssignedWorkerCanCompleteAndOnlyOnce() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = offer(issuer, 0L, 100L);
        board.post(offer, 0L);
        WorkContract contract = board.tryAccept(offer.id(), worker, 1L).orElseThrow();

        assertThrows(IllegalArgumentException.class,
                () -> contract.complete(issuer, 5L));
        contract.complete(worker, 5L);
        assertEquals(WorkContract.Status.COMPLETED, contract.status());
        assertEquals(5L, contract.finishedAt());
        assertThrows(IllegalStateException.class,
                () -> contract.complete(worker, 6L));
    }

    @Test
    void boardSnapshotRestoresOpenOffersAndContractHistory() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        WorkOfferBoard original = new WorkOfferBoard();
        WorkOffer multi = new WorkOffer(WorkOfferId.random(), issuer, "action_woodcut",
                "Cut timber", "Deliver logs", ResourceBundle.of(java.util.Map.of(LOG, 1L)),
                ResourceBundle.empty(), ResourceBundle.of(java.util.Map.of(COIN, 5L)),
                0L, 100L, null, 2);
        WorkOffer single = offer(issuer, 0L, 100L);
        original.post(multi, 0L);
        original.post(single, 0L);
        WorkContract active = original.tryAccept(multi.id(), worker, 1L).orElseThrow();
        active.markMaterialsReleased(worker);
        WorkContract completed = original.tryAccept(single.id(), ActorId.random(), 2L).orElseThrow();
        completed.complete(completed.workerId(), 3L, "Delivered");

        WorkContract restoredActive = WorkContract.restore(active.id(), active.offer(), active.workerId(),
                active.acceptedAt(), active.status(), active.finishedAt(), active.outcome(),
                active.materialsReleased());
        WorkContract restoredCompleted = WorkContract.restore(completed.id(), completed.offer(), completed.workerId(),
                completed.acceptedAt(), completed.status(), completed.finishedAt(), completed.outcome(),
                completed.materialsReleased());
        WorkOfferBoard restored = new WorkOfferBoard();
        restored.restoreSnapshot(original.allOffers(), java.util.List.of(restoredActive, restoredCompleted),
                original.openOfferIds());

        assertEquals(WorkContract.Status.ACTIVE, restored.findContract(active.id()).orElseThrow().status());
        assertTrue(restored.findContract(active.id()).orElseThrow().materialsReleased());
        assertEquals(WorkContract.Status.COMPLETED, restored.findContract(completed.id()).orElseThrow().status());
        assertEquals(1, restored.openOffers(4L).size());
        assertEquals(1, restored.remainingSlots(multi.id()));
    }

    @Test
    void completedProjectCanWithdrawItsRemainingOpenProcurementOffers() {
        ActorId issuer = ActorId.random();
        WorkProjectId projectId = WorkProjectId.random();
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = new WorkOffer(WorkOfferId.random(), issuer, "action_woodcut",
                "Gather timber", "Deliver one log", ResourceBundle.empty(),
                ResourceBundle.of(java.util.Map.of(LOG, 1L)),
                ResourceBundle.of(java.util.Map.of(COIN, 2L)), 0L, 100L, projectId, 2);
        board.post(offer, 0L);

        assertEquals(1, board.withdrawProjectOffers(projectId, issuer));
        assertTrue(board.openOffers(1L).isEmpty());
    }

    @Test
    void issuerCanCancelAnActiveContract() {
        ActorId issuer = ActorId.random();
        ActorId worker = ActorId.random();
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = offer(issuer, 0L, 100L);
        board.post(offer, 0L);
        WorkContract contract = board.tryAccept(offer.id(), worker, 1L).orElseThrow();

        contract.cancelByIssuer(issuer, 3L, "Materials became unavailable");

        assertEquals(WorkContract.Status.CANCELLED, contract.status());
        assertEquals("Materials became unavailable", contract.outcome());
    }
}
