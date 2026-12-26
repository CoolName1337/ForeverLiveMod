package foreverlive.modid.npc.social;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.RelationshipGraph;
import foreverlive.modid.domain.social.RelationshipType;
import foreverlive.modid.domain.social.SocialEntry;
import foreverlive.modid.domain.social.SocialHistory;
import foreverlive.modid.domain.social.SocialInteractionEvent;
import foreverlive.modid.domain.social.SocialInteractionPolicy;
import foreverlive.modid.domain.social.SocialRelation;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.Comparator;
import java.util.List;

/** Versioned world-level persistence adapter for social state and its evidence history. */
public final class RelationshipGraphSavedData extends SavedData {
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_OUTGOING_EDGES_PER_ACTOR = 256;

    private record Entry(String source, String target, String type, float strength, long observedAt) {
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("source").forGetter(Entry::source),
                Codec.STRING.fieldOf("target").forGetter(Entry::target),
                Codec.STRING.fieldOf("type").forGetter(Entry::type),
                Codec.FLOAT.fieldOf("strength").forGetter(Entry::strength),
                Codec.LONG.fieldOf("observed_at").forGetter(Entry::observedAt)
        ).apply(instance, Entry::new));

        static Entry from(SocialRelation relation) {
            return new Entry(relation.source().toString(), relation.target().toString(),
                    relation.type().id(), relation.strength(), relation.observedAt());
        }

        SocialRelation toDomain() {
            return new SocialRelation(ActorId.parse(source), ActorId.parse(target),
                    RelationshipType.fromId(type), strength, observedAt);
        }
    }

    private record InteractionEntry(String observer, String subject, String kind, long gameTime) {
        private static final Codec<InteractionEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("observer").forGetter(InteractionEntry::observer),
                Codec.STRING.fieldOf("subject").forGetter(InteractionEntry::subject),
                Codec.STRING.fieldOf("kind").forGetter(InteractionEntry::kind),
                Codec.LONG.fieldOf("game_time").forGetter(InteractionEntry::gameTime)
        ).apply(instance, InteractionEntry::new));

        static InteractionEntry from(SocialInteractionEvent event) {
            return new InteractionEntry(event.observerId().toString(), event.subjectId().toString(),
                    event.kind().name(), event.gameTime());
        }

        SocialInteractionEvent toDomain() {
            return new SocialInteractionEvent(ActorId.parse(observer), ActorId.parse(subject),
                    SocialInteractionEvent.Kind.valueOf(kind), gameTime);
        }
    }

    private record StoredGraph(int schemaVersion, List<Entry> relations, List<InteractionEntry> events) {
        private static final Codec<StoredGraph> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("schema_version").forGetter(StoredGraph::schemaVersion),
                Entry.CODEC.listOf().fieldOf("relations").forGetter(StoredGraph::relations),
                InteractionEntry.CODEC.listOf().optionalFieldOf("events", List.of()).forGetter(StoredGraph::events)
        ).apply(instance, StoredGraph::new));
    }

    private static final Codec<RelationshipGraphSavedData> CODEC = StoredGraph.CODEC.xmap(
            RelationshipGraphSavedData::new,
            data -> new StoredGraph(SCHEMA_VERSION,
                    data.graph.allRelations().stream().map(Entry::from).toList(),
                    data.history.snapshot().stream().map(InteractionEntry::from).toList()));

    private static final SavedDataType<RelationshipGraphSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("forever_live", "relationships"),
            RelationshipGraphSavedData::new,
            CODEC,
            null
    );

    private final RelationshipGraph graph = new RelationshipGraph();
    private final SocialHistory history = new SocialHistory();

    public RelationshipGraphSavedData() { }

    private RelationshipGraphSavedData(StoredGraph stored) {
        if (stored.schemaVersion() != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported relationship graph schema: " + stored.schemaVersion());
        }
        for (Entry entry : stored.relations()) {
            try {
                graph.put(entry.toDomain());
            } catch (IllegalArgumentException exception) {
                // A malformed edge must not prevent the rest of the world's graph loading.
            }
        }
        for (InteractionEntry entry : stored.events()) {
            try {
                history.record(entry.toDomain());
            } catch (IllegalArgumentException exception) {
                // Keep valid social history even if one legacy event is malformed.
            }
        }
    }

    public static RelationshipGraphSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public RelationshipGraph graph() { return graph; }
    public SocialHistory history() { return history; }

    public void record(SocialInteractionEvent event) {
        if (!history.record(event)) return;
        SocialInteractionPolicy.apply(event, graph);
        trimWeakEdges(event.observerId(), event.gameTime());
        setDirty();
    }

    /** Imports the previous per-NPC social-memory format once, then stores it world-wide. */
    public void importLegacy(ActorId observer, List<SocialEntry> legacyRelations, long now) {
        boolean changed = false;
        for (SocialEntry old : legacyRelations) {
            if (old == null || observer.equals(old.getTargetId())) continue;
            long tick = old.getLastInteractionTick();
            changed |= putIfNewer(new SocialRelation(observer, old.getTargetId(),
                    RelationshipType.AFFECTION, old.getOpinion(), tick));
            changed |= putIfNewer(new SocialRelation(observer, old.getTargetId(),
                    RelationshipType.TRUST, old.getTrust() - 50.0f, tick));
            changed |= putIfNewer(new SocialRelation(observer, old.getTargetId(),
                    RelationshipType.FEAR, old.getFear(), tick));
            changed |= putIfNewer(new SocialRelation(observer, old.getTargetId(),
                    RelationshipType.RESPECT, old.getRespect() - 50.0f, tick));
        }
        if (changed) {
            trimWeakEdges(observer, now);
            setDirty();
        }
    }

    private boolean putIfNewer(SocialRelation candidate) {
        SocialRelation previous = graph.find(candidate.source(), candidate.target(), candidate.type()).orElse(null);
        if (previous != null && previous.observedAt() > candidate.observedAt()) return false;
        graph.put(candidate);
        return true;
    }

    /**
     * Bounds ordinary social history while never evicting kinship, debt, or explicit obligations.
     * Weak and old impressions are discarded before strong/recent evidence.
     */
    private void trimWeakEdges(ActorId actor, long now) {
        while (graph.outgoingFrom(actor).size() > MAX_OUTGOING_EDGES_PER_ACTOR) {
            SocialRelation eviction = graph.outgoingFrom(actor).stream()
                    .filter(edge -> edge.type() != RelationshipType.KINSHIP
                            && edge.type() != RelationshipType.DEBT
                            && edge.type() != RelationshipType.OBLIGATION)
                    .min(Comparator.comparingDouble(edge -> retentionScore(edge, now)))
                    .orElse(null);
            if (eviction == null) return;
            graph.remove(eviction.source(), eviction.target(), eviction.type());
        }
    }

    private static double retentionScore(SocialRelation edge, long now) {
        long age = Math.max(0L, now - edge.observedAt());
        return Math.abs(edge.strength()) - Math.min(100.0, age / 24_000.0);
    }
}
