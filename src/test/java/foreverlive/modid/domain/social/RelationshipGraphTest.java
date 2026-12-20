package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RelationshipGraphTest {
    @Test
    void keepsDifferentRelationshipTypesAsSeparateEdges() {
        RelationshipGraph graph = new RelationshipGraph();
        ActorId worker = ActorId.random();
        ActorId issuer = ActorId.random();

        graph.adjust(worker, issuer, RelationshipType.TRUST, 35.0f, 10L);
        graph.adjust(worker, issuer, RelationshipType.DEBT, -20.0f, 10L);

        assertEquals(2, graph.size());
        assertEquals(35.0f, graph.find(worker, issuer, RelationshipType.TRUST).orElseThrow().strength());
        assertEquals(-20.0f, graph.find(worker, issuer, RelationshipType.DEBT).orElseThrow().strength());
    }

    @Test
    void evidenceAdjustmentsAreClampedAndCannotTravelBackInTime() {
        RelationshipGraph graph = new RelationshipGraph();
        ActorId a = ActorId.random();
        ActorId b = ActorId.random();

        assertEquals(100.0f, graph.adjust(a, b, RelationshipType.TRUST, 150.0f, 5L).strength());
        assertThrows(IllegalArgumentException.class,
                () -> graph.adjust(a, b, RelationshipType.TRUST, -10.0f, 4L));
    }

    @Test
    void removingActorRemovesAllIncidentEdges() {
        RelationshipGraph graph = new RelationshipGraph();
        ActorId a = ActorId.random();
        ActorId b = ActorId.random();
        ActorId c = ActorId.random();
        graph.adjust(a, b, RelationshipType.TRUST, 10.0f, 1L);
        graph.adjust(c, a, RelationshipType.HOSTILITY, 10.0f, 1L);
        graph.adjust(b, c, RelationshipType.KINSHIP, 10.0f, 1L);

        assertEquals(2, graph.removeActor(a));
        assertEquals(1, graph.size());
    }

    @Test
    void returnedRelationListsAreImmutableSnapshots() {
        RelationshipGraph graph = new RelationshipGraph();
        ActorId a = ActorId.random();
        ActorId b = ActorId.random();
        graph.adjust(a, b, RelationshipType.RESPECT, 10.0f, 1L);

        assertThrows(UnsupportedOperationException.class,
                () -> graph.relationsOf(a).clear());
    }
}
