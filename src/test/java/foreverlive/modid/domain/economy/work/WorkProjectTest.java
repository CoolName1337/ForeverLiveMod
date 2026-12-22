package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkProjectTest {
    private static final ResourceId LOG = new ResourceId("minecraft:oak_log");

    @Test
    void projectTracksOnlyVerifiedDeliveredResourcesAndContributorShares() {
        ActorId founder = ActorId.random();
        ActorId woodcutter = ActorId.random();
        WorkProject project = new WorkProject(WorkProjectId.random(), founder,
                "Build shelter", "Gather timber for a shelter",
                ResourceBundle.of(java.util.Map.of(LOG, 8L)), 10L);

        project.recordDelivery(woodcutter, ResourceBundle.of(java.util.Map.of(LOG, 3L)), 20L);
        assertEquals(3L, project.delivered(LOG));
        assertEquals(5L, project.remaining(LOG));
        assertEquals(3L, project.contributions().get(woodcutter).amountOf(LOG));
        assertEquals(WorkProject.Status.OPEN, project.status());

        project.recordDelivery(founder, ResourceBundle.of(java.util.Map.of(LOG, 10L)), 30L);
        assertEquals(0L, project.remaining(LOG));
        assertEquals(WorkProject.Status.COMPLETED, project.status());
        assertEquals(30L, project.finishedAt());
    }

    @Test
    void projectProgressAndContributorSharesSurviveRehydration() {
        ActorId founder = ActorId.random();
        ActorId contributor = ActorId.random();
        WorkProject original = new WorkProject(WorkProjectId.random(), founder,
                "Build shelter", "Gather timber", ResourceBundle.of(java.util.Map.of(LOG, 4L)), 5L);
        original.recordDelivery(contributor, ResourceBundle.of(java.util.Map.of(LOG, 2L)), 10L);

        WorkProject restored = WorkProject.restore(original.id(), original.founderId(),
                original.title(), original.description(), original.target(), original.createdAt(),
                original.deliveredBundle(), original.contributions(), original.status(), original.finishedAt());

        assertEquals(2L, restored.delivered(LOG));
        assertEquals(2L, restored.remaining(LOG));
        assertEquals(2L, restored.contributions().get(contributor).amountOf(LOG));
        assertEquals(WorkProject.Status.OPEN, restored.status());
    }

    @Test
    void acceptedContractsCanSettleWithoutMutatingAProjectThatClosedMeanwhile() {
        ActorId founder = ActorId.random();
        ActorId firstWorker = ActorId.random();
        ActorId secondWorker = ActorId.random();
        WorkProject project = new WorkProject(WorkProjectId.random(), founder,
                "Gather one log", "Procurement", ResourceBundle.of(java.util.Map.of(LOG, 1L)), 0L);
        ResourceBundle oneLog = ResourceBundle.of(java.util.Map.of(LOG, 1L));
        project.recordDelivery(firstWorker, oneLog, 10L);

        assertEquals(WorkProject.Status.COMPLETED, project.status());
        assertDoesNotThrow(() -> project.recordDelivery(secondWorker, oneLog, 11L));
        assertEquals(1L, project.delivered(LOG));
        assertFalse(project.contributions().containsKey(secondWorker));
    }

    @Test
    void projectCannotBeCancelledByAnotherActorAndClosedProjectsIgnoreLateDelivery() {
        ActorId founder = ActorId.random();
        WorkProject project = new WorkProject(WorkProjectId.random(), founder,
                "Gather food", "", ResourceBundle.of(java.util.Map.of(LOG, 1L)), 0L);

        assertThrows(IllegalArgumentException.class,
                () -> project.cancel(ActorId.random(), 1L));
        project.recordDelivery(ActorId.random(), ResourceBundle.of(java.util.Map.of(LOG, 1L)), 2L);
        assertDoesNotThrow(
                () -> project.recordDelivery(ActorId.random(), ResourceBundle.of(java.util.Map.of(LOG, 1L)), 3L));
        assertEquals(1L, project.delivered(LOG));
    }
}
