package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Domain-owned directed social graph.
 *
 * <p>Each edge represents one typed relation between two actors. Trust, debt,
 * kinship, hostility and obligations remain separate facts instead of being
 * collapsed into a single "relationship with employer" field.</p>
 *
 * <p>This in-memory aggregate is deliberately independent of Minecraft.
 * World persistence, evidence provenance and time-based decay are separate
 * policies to be added at the simulation/application boundary.</p>
 */
public final class RelationshipGraph {
    private record EdgeKey(ActorId source, ActorId target, RelationshipType type) {}

    private final Map<EdgeKey, SocialRelation> edges = new LinkedHashMap<>();

    public void put(SocialRelation relation) {
        Objects.requireNonNull(relation, "relation");
        EdgeKey key = new EdgeKey(relation.source(), relation.target(), relation.type());
        SocialRelation current = edges.get(key);
        if (current != null && relation.observedAt() < current.observedAt()) {
            throw new IllegalArgumentException("Cannot replace a relation with older information");
        }
        edges.put(key, relation);
    }

    /** Applies new evidence to one typed edge, clamping its strength to [-100, 100]. */
    public SocialRelation adjust(
            ActorId source,
            ActorId target,
            RelationshipType type,
            float delta,
            long observedAt
    ) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(type, "type");
        if (!Float.isFinite(delta)) throw new IllegalArgumentException("delta must be finite");
        Optional<SocialRelation> previous = find(source, target, type);
        if (previous.isPresent() && observedAt < previous.get().observedAt()) {
            throw new IllegalArgumentException("Evidence time precedes the current relation");
        }
        float strength = Math.max(-100.0f, Math.min(100.0f,
                previous.map(SocialRelation::strength).orElse(0.0f) + delta));
        SocialRelation updated = new SocialRelation(source, target, type, strength, observedAt);
        put(updated);
        return updated;
    }

    public Optional<SocialRelation> find(ActorId source, ActorId target, RelationshipType type) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(type, "type");
        return Optional.ofNullable(edges.get(new EdgeKey(source, target, type)));
    }

    /** Returns an immutable copy of all outgoing and incoming edges for an actor. */
    public List<SocialRelation> relationsOf(ActorId actor) {
        Objects.requireNonNull(actor, "actor");
        List<SocialRelation> result = new ArrayList<>();
        for (SocialRelation relation : edges.values()) {
            if (relation.source().equals(actor) || relation.target().equals(actor)) {
                result.add(relation);
            }
        }
        return List.copyOf(result);
    }

    public List<SocialRelation> outgoingFrom(ActorId actor) {
        Objects.requireNonNull(actor, "actor");
        return edges.values().stream().filter(edge -> edge.source().equals(actor)).toList();
    }

    public boolean remove(ActorId source, ActorId target, RelationshipType type) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(type, "type");
        return edges.remove(new EdgeKey(source, target, type)) != null;
    }

    public int removeActor(ActorId actor) {
        Objects.requireNonNull(actor, "actor");
        int before = edges.size();
        edges.keySet().removeIf(key -> key.source().equals(actor) || key.target().equals(actor));
        return before - edges.size();
    }

    /** Immutable snapshot used by persistence adapters. */
    public List<SocialRelation> allRelations() {
        return List.copyOf(edges.values());
    }

    /** Restores a snapshot, applying the same monotonic-time and key invariants as put(). */
    public void restoreRelations(List<SocialRelation> relations) {
        Objects.requireNonNull(relations, "relations");
        edges.clear();
        for (SocialRelation relation : relations) put(relation);
    }

    public int size() {
        return edges.size();
    }
}
