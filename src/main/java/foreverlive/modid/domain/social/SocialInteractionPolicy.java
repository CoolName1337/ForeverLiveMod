package foreverlive.modid.domain.social;

import java.util.Objects;

/** Converts observed social events into independent typed relationship changes. */
public final class SocialInteractionPolicy {
    private SocialInteractionPolicy() { }

    public static void apply(SocialInteractionEvent event, RelationshipGraph graph) {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(graph, "graph");
        switch (event.kind()) {
            // A first encounter establishes familiarity, not trust or affection.
            case MET -> graph.adjust(event.observerId(), event.subjectId(),
                    RelationshipType.FAMILIARITY, 2.0f, event.gameTime());
            case TALKED -> {
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.FAMILIARITY, 2.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.TRUST, 1.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.AFFECTION, 1.0f, event.gameTime());
            }
            case ATTACKED -> {
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.TRUST, -20.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.FEAR, 15.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.HOSTILITY, 25.0f, event.gameTime());
            }
            case HELPED -> {
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.TRUST, 10.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.AFFECTION, 8.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.RESPECT, 5.0f, event.gameTime());
            }
            case COOPERATED -> {
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.FAMILIARITY, 2.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.TRUST, 5.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.RESPECT, 3.0f, event.gameTime());
            }
            case TRADED -> {
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.FAMILIARITY, 1.0f, event.gameTime());
                graph.adjust(event.observerId(), event.subjectId(), RelationshipType.TRUST, 2.0f, event.gameTime());
            }
        }
    }
}
