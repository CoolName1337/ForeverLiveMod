package foreverlive.modid.application.work;

import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.economy.resource.ResourceStore;
import foreverlive.modid.domain.economy.work.WorkOfferBoard;
import foreverlive.modid.domain.economy.work.WorkProject;
import foreverlive.modid.domain.economy.work.WorkProjectId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkOfferPublishingServiceTest {
    private static final ResourceId LOG = new ResourceId("minecraft:oak_log");
    private static final ResourceId COIN = new ResourceId("foreverlive:coin");

    @Test
    void founderCanPublishFundedMultiWorkerProcurementOffer() {
        ActorId founder = ActorId.random();
        WorkProject project = new WorkProject(WorkProjectId.random(), founder,
                "Build shelter", "Gather logs", ResourceBundle.of(Map.of(LOG, 4L)), 0L);
        WorkOfferBoard board = new WorkOfferBoard();
        WorkOfferPublishingService publisher = new WorkOfferPublishingService(board);
        MemoryStore treasury = new MemoryStore(Map.of(COIN, 8L));

        var offer = publisher.postProjectResourceOffer(founder, project, treasury, ActionType.WOODCUT,
                LOG, 1L, ResourceBundle.of(Map.of(COIN, 4L)),
                "Cut one oak log", "Harvest and deliver one oak log", 1L, 100L, 2).orElseThrow();

        assertEquals(project.id(), offer.projectId());
        assertEquals(1L, offer.expectedOutput().amountOf(LOG));
        assertEquals(2, offer.workerSlots());
        assertEquals(2, board.openOffers(2L).getFirst().workerSlots());
        assertEquals(8L, treasury.snapshot().contents().amountOf(COIN),
                "publication advertises a backed reward but does not spend it");
    }

    @Test
    void offerCannotPromiseMoreProjectOutputThanRemainsOrUseAnotherFoundersProject() {
        ActorId founder = ActorId.random();
        WorkProject project = new WorkProject(WorkProjectId.random(), founder,
                "Gather timber", "", ResourceBundle.of(Map.of(LOG, 2L)), 0L);
        WorkOfferPublishingService publisher = new WorkOfferPublishingService(new WorkOfferBoard());
        MemoryStore treasury = new MemoryStore(Map.of(COIN, 10L));

        assertTrue(publisher.postProjectResourceOffer(founder, project, treasury, ActionType.WOODCUT,
                LOG, 2L, ResourceBundle.of(Map.of(COIN, 1L)),
                "Gather logs", "", 1L, 100L, 2).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> publisher.postProjectResourceOffer(
                ActorId.random(), project, treasury, ActionType.WOODCUT, LOG, 1L,
                ResourceBundle.of(Map.of(COIN, 1L)), "Gather logs", "", 1L, 100L, 1));
    }

    @Test
    void constructionOfferRequiresIssuerToOwnItsReward() {
        ActorId issuer = ActorId.random();
        WorkOfferPublishingService publisher = new WorkOfferPublishingService(new WorkOfferBoard());
        MemoryStore treasury = new MemoryStore(Map.of());
        assertTrue(publisher.postConstructionOffer(issuer, treasury, ActionType.BUILD_CAMPFIRE,
                ResourceBundle.of(Map.of(new ResourceId("minecraft:campfire"), 1L)),
                ResourceBundle.of(Map.of(COIN, 1L)), "Place a campfire", "", 1L, 100L).isEmpty());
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
                long next = amounts.get(id) - amount;
                if (next == 0L) amounts.remove(id); else amounts.put(id, next);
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
