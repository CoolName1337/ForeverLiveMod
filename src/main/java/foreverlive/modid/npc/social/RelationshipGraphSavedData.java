package foreverlive.modid.npc.social;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.RelationshipGraph;
import foreverlive.modid.domain.social.RelationshipType;
import foreverlive.modid.domain.social.SocialEntry;
import foreverlive.modid.domain.social.SocialInteractionEvent;
import foreverlive.modid.domain.social.SocialInteractionPolicy;
import foreverlive.modid.domain.social.SocialRelation;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.List;

/** World-level persistence adapter for the canonical directed social graph. */
public final class RelationshipGraphSavedData extends SavedData {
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

    private static final Codec<RelationshipGraphSavedData> CODEC = Entry.CODEC.listOf()
            .xmap(RelationshipGraphSavedData::new,
                    data -> data.graph.allRelations().stream().map(Entry::from).toList());

    private static final SavedDataType<RelationshipGraphSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("forever_live", "relationships"),
            RelationshipGraphSavedData::new,
            CODEC,
            null
    );

    private final RelationshipGraph graph = new RelationshipGraph();

    public RelationshipGraphSavedData() { }

    private RelationshipGraphSavedData(List<Entry> stored) {
        for (Entry entry : stored) {
            try {
                graph.put(entry.toDomain());
            } catch (IllegalArgumentException exception) {
                // A malformed edge must not prevent the rest of the world's social graph loading.
            }
        }
    }

    public static RelationshipGraphSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public RelationshipGraph graph() { return graph; }

    public void record(SocialInteractionEvent event) {
        SocialInteractionPolicy.apply(event, graph);
        setDirty();
    }

    /** Imports the previous per-NPC social-memory format once, then stores it world-wide. */
    public void importLegacy(ActorId observer, List<SocialEntry> legacyRelations) {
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
        if (changed) setDirty();
    }

    private boolean putIfNewer(SocialRelation candidate) {
        SocialRelation previous = graph.find(candidate.source(), candidate.target(), candidate.type()).orElse(null);
        if (previous != null && previous.observedAt() > candidate.observedAt()) return false;
        graph.put(candidate);
        return true;
    }
}
