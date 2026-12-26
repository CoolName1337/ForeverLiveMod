package foreverlive.modid.domain.social;

import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SocialRequestBoardTest {
    @Test
    void requestIsOnlyReturnedWhenItsAuthorMeetsTheListener() {
        SocialRequestBoard board = new SocialRequestBoard();
        ActorId author = ActorId.random();
        ActorId listener = ActorId.random();
        ActorId stranger = ActorId.random();
        SocialRequest request = SocialRequest.food(author, new ResourceId("minecraft:bread"), 10L, 100L);
        board.publish(request, 10L);

        assertTrue(board.openBetween(author, listener, 20L).isEmpty());
        assertTrue(board.disclose(request.id(), listener, author, 20L));
        assertEquals(1, board.openBetween(author, listener, 20L).size());
        assertTrue(board.openBetween(author, stranger, 20L).isEmpty());
        assertTrue(board.openBetween(listener, author, 20L).isEmpty());
    }

    @Test
    void duplicateOpenRequestsFromOneAuthorAreDeduplicated() {
        SocialRequestBoard board = new SocialRequestBoard();
        ActorId author = ActorId.random();
        SocialRequest first = SocialRequest.food(author, new ResourceId("minecraft:bread"), 10L, 100L);
        SocialRequest second = SocialRequest.food(author, new ResourceId("minecraft:bread"), 20L, 110L);

        board.publish(first, 10L);
        assertEquals(first, board.publish(second, 20L));
        assertEquals(1, board.all().size());
    }

    @Test
    void openRequestCanBeReducedToTheRemainingNeed() {
        SocialRequest request = SocialRequest.food(ActorId.random(),
                new ResourceId("minecraft:bread"), 2L, 10L, 100L);

        SocialRequest reduced = request.withAmount(1L);
        assertEquals(request.id(), reduced.id());
        assertEquals(1L, reduced.amount());
        assertThrows(IllegalStateException.class,
                () -> request.accept(ActorId.random(), 20L).withAmount(1L));
    }

    @Test
    void foodAndWaterRequestsAreIndependentKinds() {
        ActorId author = ActorId.random();
        SocialRequestBoard board = new SocialRequestBoard();
        SocialRequest food = SocialRequest.food(author, new ResourceId("minecraft:bread"), 10L, 100L);
        SocialRequest water = SocialRequest.water(author, new ResourceId("minecraft:potion"), 10L, 100L);

        assertEquals(food, board.publish(food, 10L));
        assertEquals(water, board.publish(water, 10L));
        assertEquals(2, board.all().size());
        assertEquals(SocialRequest.Kind.WATER, water.kind());
    }

    @Test
    void requestLifecycleRequiresAcceptanceBeforeDelivery() {
        ActorId author = ActorId.random();
        ActorId helper = ActorId.random();
        SocialRequest request = SocialRequest.food(author, new ResourceId("minecraft:bread"), 10L, 100L);

        assertThrows(IllegalStateException.class, () -> request.deliver(20L));
        SocialRequest accepted = request.accept(helper, 20L);
        assertEquals(SocialRequest.Status.ACCEPTED, accepted.status());
        assertEquals(SocialRequest.Status.DELIVERED, accepted.deliver(21L).status());
        assertEquals(SocialRequest.Status.OPEN, accepted.reopenAfterFailedDelivery(21L).status());
    }

    @Test
    void foodRequestCanDeclareAnExplicitQuantity() {
        SocialRequest request = SocialRequest.food(ActorId.random(),
                new ResourceId("minecraft:bread"), 3L, 10L, 100L);

        assertEquals(3L, request.amount());
        assertThrows(IllegalArgumentException.class, () -> SocialRequest.food(
                ActorId.random(), new ResourceId("minecraft:bread"), 0L, 10L, 100L));
    }

    @Test
    void requestsExpireAndCannotBeAcceptedAfterExpiry() {
        SocialRequest request = SocialRequest.food(ActorId.random(),
                new ResourceId("minecraft:bread"), 10L, 20L);
        assertEquals(SocialRequest.Status.EXPIRED, request.expire(20L).status());
        assertThrows(IllegalStateException.class, () -> request.accept(ActorId.random(), 20L));
    }

    @Test
    void requestKnowledgeMovesOnlyThroughAnActorWhoAlreadyKnowsIt() {
        SocialRequestBoard board = new SocialRequestBoard();
        ActorId author = ActorId.random();
        ActorId firstListener = ActorId.random();
        ActorId secondListener = ActorId.random();
        SocialRequest request = board.publish(SocialRequest.food(author,
                new ResourceId("minecraft:bread"), 10L, 100L), 10L);

        assertFalse(board.isKnownBy(request.id(), firstListener));
        assertTrue(board.disclose(request.id(), firstListener, author, 20L));
        assertTrue(board.isKnownBy(request.id(), firstListener));
        assertTrue(board.disclose(request.id(), secondListener, firstListener, 30L));
        assertTrue(board.isKnownBy(request.id(), secondListener));
        assertFalse(board.disclose(request.id(), ActorId.random(), ActorId.random(), 30L));
    }

    @Test
    void requestKnowledgeCanBeRestoredSeparatelyFromTheRequest() {
        SocialRequestBoard original = new SocialRequestBoard();
        ActorId author = ActorId.random();
        ActorId listener = ActorId.random();
        SocialRequest request = original.publish(SocialRequest.food(author,
                new ResourceId("minecraft:bread"), 10L, 100L), 10L);
        original.disclose(request.id(), listener, author, 20L);

        SocialRequestBoard restored = new SocialRequestBoard();
        restored.restore(original.all());
        restored.restoreKnowledge(original.knowledgeSnapshot());

        assertTrue(restored.isKnownBy(request.id(), author));
        assertTrue(restored.isKnownBy(request.id(), listener));
    }

    @Test
    void boardRestoresBoundedRequestSnapshot() {
        SocialRequestBoard original = new SocialRequestBoard();
        original.publish(SocialRequest.food(ActorId.random(),
                new ResourceId("minecraft:bread"), 10L, 100L), 10L);
        SocialRequestBoard restored = new SocialRequestBoard();
        restored.restore(original.all());
        assertEquals(original.all(), restored.all());
    }
}
