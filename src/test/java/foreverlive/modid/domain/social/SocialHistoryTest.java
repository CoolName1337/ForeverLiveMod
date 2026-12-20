package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SocialHistoryTest {
    @Test
    void recordsDirectedEventsAndReturnsImmutableActorHistory() {
        ActorId first = ActorId.random();
        ActorId second = ActorId.random();
        SocialHistory history = new SocialHistory();
        SocialInteractionEvent event = new SocialInteractionEvent(
                first, second, SocialInteractionEvent.Kind.TALKED, 100L);

        assertTrue(history.record(event));
        assertFalse(history.record(event));
        assertTrue(history.eventsObservedBy(first).contains(event));
        assertTrue(history.eventsObservedBy(second).isEmpty());
        assertThrows(UnsupportedOperationException.class,
                () -> history.eventsObservedBy(first).clear());
    }

    @Test
    void recentHistoryUsesObserverSubjectAndTimeWindow() {
        ActorId observer = ActorId.random();
        ActorId subject = ActorId.random();
        SocialHistory history = new SocialHistory();
        history.record(new SocialInteractionEvent(
                observer, subject, SocialInteractionEvent.Kind.TALKED, 100L));

        assertTrue(history.interactedRecently(observer, subject,
                SocialInteractionEvent.Kind.TALKED, 150L, 100L));
        assertFalse(history.interactedRecently(observer, subject,
                SocialInteractionEvent.Kind.TALKED, 250L, 100L));
    }

    @Test
    void restoreSortsDeduplicatesAndEnforcesPerActorBound() {
        ActorId observer = ActorId.random();
        SocialHistory history = new SocialHistory();
        var events = new java.util.ArrayList<SocialInteractionEvent>();
        for (int i = 0; i < 70; i++) {
            events.add(new SocialInteractionEvent(observer, ActorId.random(),
                    SocialInteractionEvent.Kind.MET, i));
        }
        events.add(events.get(69));

        history.restore(events);

        assertEquals(64, history.eventsObservedBy(observer).size());
        assertEquals(6L, history.eventsObservedBy(observer).getFirst().gameTime());
        assertEquals(69L, history.eventsObservedBy(observer).getLast().gameTime());
    }

    @Test
    void snapshotCanBeRestoredWithoutLosingEvents() {
        ActorId observer = ActorId.random();
        SocialHistory original = new SocialHistory();
        original.record(new SocialInteractionEvent(observer, ActorId.random(),
                SocialInteractionEvent.Kind.HELPED, 42L));
        original.record(new SocialInteractionEvent(observer, ActorId.random(),
                SocialInteractionEvent.Kind.ATTACKED, 43L));

        SocialHistory restored = new SocialHistory();
        restored.restore(original.snapshot());

        assertEquals(original.snapshot(), restored.snapshot());
    }
}
