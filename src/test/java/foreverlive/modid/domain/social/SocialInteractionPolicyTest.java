package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SocialInteractionPolicyTest {
    @Test
    void attackDamagesTrustAndCreatesFearAndHostilityInObservedDirection() {
        ActorId victim = ActorId.random();
        ActorId attacker = ActorId.random();
        RelationshipGraph graph = new RelationshipGraph();

        SocialInteractionPolicy.apply(new SocialInteractionEvent(
                victim, attacker, SocialInteractionEvent.Kind.ATTACKED, 120L), graph);

        assertEquals(-20.0f, graph.find(victim, attacker, RelationshipType.TRUST).orElseThrow().strength());
        assertEquals(15.0f, graph.find(victim, attacker, RelationshipType.FEAR).orElseThrow().strength());
        assertEquals(25.0f, graph.find(victim, attacker, RelationshipType.HOSTILITY).orElseThrow().strength());
        assertTrue(graph.find(attacker, victim, RelationshipType.HOSTILITY).isEmpty());
    }

    @Test
    void helpingBuildsIndependentPositiveRelations() {
        ActorId recipient = ActorId.random();
        ActorId helper = ActorId.random();
        RelationshipGraph graph = new RelationshipGraph();

        SocialInteractionPolicy.apply(new SocialInteractionEvent(
                recipient, helper, SocialInteractionEvent.Kind.HELPED, 250L), graph);

        assertEquals(10.0f, graph.find(recipient, helper, RelationshipType.TRUST).orElseThrow().strength());
        assertEquals(8.0f, graph.find(recipient, helper, RelationshipType.AFFECTION).orElseThrow().strength());
        assertEquals(5.0f, graph.find(recipient, helper, RelationshipType.RESPECT).orElseThrow().strength());
    }

    @Test
    void meetingAndConversationCreateSmallDirectionalRelationshipChanges() {
        ActorId observer = ActorId.random();
        ActorId subject = ActorId.random();
        RelationshipGraph graph = new RelationshipGraph();

        SocialInteractionPolicy.apply(new SocialInteractionEvent(
                observer, subject, SocialInteractionEvent.Kind.MET, 10L), graph);
        SocialInteractionPolicy.apply(new SocialInteractionEvent(
                observer, subject, SocialInteractionEvent.Kind.TALKED, 20L), graph);

        assertEquals(4.0f, graph.find(observer, subject, RelationshipType.FAMILIARITY).orElseThrow().strength());
        assertEquals(1.0f, graph.find(observer, subject, RelationshipType.TRUST).orElseThrow().strength());
        assertEquals(1.0f, graph.find(observer, subject, RelationshipType.AFFECTION).orElseThrow().strength());
        assertTrue(graph.find(observer, subject, RelationshipType.RESPECT).isEmpty());
        assertTrue(graph.find(subject, observer, RelationshipType.TRUST).isEmpty());
    }

    @Test
    void graphRestoresAnImmutableSnapshot() {
        ActorId first = ActorId.random();
        ActorId second = ActorId.random();
        SocialRelation relation = new SocialRelation(first, second, RelationshipType.KINSHIP, 75.0f, 10L);
        RelationshipGraph graph = new RelationshipGraph();

        graph.restoreRelations(java.util.List.of(relation));

        assertEquals(java.util.List.of(relation), graph.allRelations());
        assertThrows(UnsupportedOperationException.class, () -> graph.allRelations().clear());
    }
}
