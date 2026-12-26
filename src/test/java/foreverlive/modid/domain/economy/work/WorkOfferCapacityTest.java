package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkOfferCapacityTest {
    private static final ResourceId COIN = new ResourceId("foreverlive:coin");

    @Test
    void oneOfferCanBeAcceptedBySeveralWorkersUpToItsCapacity() {
        ActorId issuer = ActorId.random();
        WorkOffer offer = new WorkOffer(WorkOfferId.random(), issuer, "action_woodcut",
                "Cut timber", "Gather logs", ResourceBundle.empty(),
                ResourceBundle.of(java.util.Map.of(COIN, 5L)), 0L, 100L, null, 3);
        WorkOfferBoard board = new WorkOfferBoard();
        board.post(offer, 0L);

        assertTrue(board.tryAccept(offer.id(), ActorId.random(), 1L).isPresent());
        assertTrue(board.tryAccept(offer.id(), ActorId.random(), 2L).isPresent());
        assertEquals(1, board.openOffers(2L).size());
        assertEquals(1, board.remainingSlots(offer.id()));
        assertTrue(board.tryAccept(offer.id(), ActorId.random(), 3L).isPresent());
        assertTrue(board.openOffers(3L).isEmpty());
        assertTrue(board.tryAccept(offer.id(), ActorId.random(), 4L).isEmpty());
        assertEquals(3, board.contracts().size());
    }
}
