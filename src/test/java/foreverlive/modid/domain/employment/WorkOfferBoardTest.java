package foreverlive.modid.domain.employment;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class WorkOfferBoardTest {
    private static final ActorId EMPLOYER = ActorId.random();
    private static final ActorId WORKER = ActorId.random();
    private static final ResourceBundle WAGE = ResourceBundle.of(
            Map.of(new ResourceId("minecraft:emerald"), 2L));

    private WorkOffer offer(Optional<ActorId> candidate, long expiry) {
        return new WorkOffer(WorkOfferId.random(), EMPLOYER, candidate,
                new WorkActivityId("forever_live:woodcutting"), WAGE, 10L, expiry);
    }

    @Test
    void publishedOfferCanBeFoundByEligibleAgent() {
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = offer(Optional.empty(), 100L);
        assertTrue(board.publish(offer));
        assertEquals(1, board.availableTo(WORKER, 20L, 8).size());
        assertTrue(board.availableTo(WORKER, 100L, 8).isEmpty());
        assertTrue(board.availableTo(WORKER, 20L, 0).isEmpty());
    }

    @Test
    void acceptingOfferCreatesOneContractAndConsumesOpportunity() {
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = offer(Optional.of(WORKER), 100L);
        assertTrue(board.publish(offer));

        EmploymentContract accepted = board.accept(offer.id(), WORKER, 20L).orElseThrow();
        assertEquals(EmploymentContract.Status.ACTIVE, accepted.status());
        assertEquals(accepted, board.findActiveContract(WORKER).orElseThrow());
        assertTrue(board.availableTo(WORKER, 21L, 8).isEmpty());
        assertEquals(0, board.openOfferCount(21L));
        assertTrue(board.accept(offer.id(), WORKER, 21L).isEmpty());
    }

    @Test
    void agentCannotAcceptAnotherOfferWhileAlreadyEmployed() {
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer first = offer(Optional.of(WORKER), 100L);
        WorkOffer second = offer(Optional.of(WORKER), 100L);
        board.publish(first);
        board.publish(second);

        assertTrue(board.accept(first.id(), WORKER, 20L).isPresent());
        assertTrue(board.accept(second.id(), WORKER, 21L).isEmpty());
    }

    @Test
    void closingContractReleasesAgentForAnotherOffer() {
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer first = offer(Optional.of(WORKER), 100L);
        WorkOffer second = offer(Optional.of(WORKER), 100L);
        board.publish(first);
        board.publish(second);

        EmploymentContract accepted = board.accept(first.id(), WORKER, 20L).orElseThrow();
        assertTrue(board.complete(accepted.id(), 50L).isPresent());
        assertTrue(board.findActiveContract(WORKER).isEmpty());
        assertTrue(board.accept(second.id(), WORKER, 51L).isPresent());
    }

    @Test
    void invalidAcceptanceDoesNotMutateBoard() {
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOffer offer = offer(Optional.of(WORKER), 30L);
        board.publish(offer);

        assertTrue(board.accept(offer.id(), WORKER, 30L).isEmpty());
        assertEquals(0, board.contracts().size());
        assertEquals(1, board.openOfferCount(20L));
    }
}
