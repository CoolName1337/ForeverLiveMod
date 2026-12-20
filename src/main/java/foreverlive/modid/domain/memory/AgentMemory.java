package foreverlive.modid.domain.memory;

import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Bounded semantic and working memory made entirely of domain values. */
public final class AgentMemory {
    public static final int MAX_WORKING_FACTS_PER_CATEGORY = 50;
    public static final int MAX_PERSISTENT_FACTS = 256;

    private final Map<String, List<MemoryFact>> working = new HashMap<>();
    private final LinkedHashMap<FactKey, MemoryFact> persistent = new LinkedHashMap<>();

    private record FactKey(String category, ActorId subjectId, WorldPosition position) { }

    public void remember(MemoryFact fact) {
        Objects.requireNonNull(fact, "fact");
        expire(fact.observedAtTick());
        FactKey key = keyOf(fact);
        if (fact.isPersistent() || fact.importance() >= 90) {
            removeWorkingDuplicate(fact);
            persistent.put(key, fact);
            trimPersistent();
            return;
        }

        persistent.remove(key);
        List<MemoryFact> facts = working.computeIfAbsent(fact.category(),
                ignored -> new ArrayList<>(MAX_WORKING_FACTS_PER_CATEGORY));
        for (int i = 0; i < facts.size(); i++) {
            if (sameIdentity(facts.get(i), fact)) {
                facts.set(i, fact);
                return;
            }
        }
        if (facts.size() < MAX_WORKING_FACTS_PER_CATEGORY) {
            facts.add(fact);
            return;
        }

        int weakestIndex = 0;
        MemoryFact weakest = facts.get(0);
        for (int i = 1; i < facts.size(); i++) {
            MemoryFact candidate = facts.get(i);
            if (candidate.importance() < weakest.importance()
                    || (candidate.importance() == weakest.importance()
                    && candidate.observedAtTick() < weakest.observedAtTick())) {
                weakest = candidate;
                weakestIndex = i;
            }
        }
        if (fact.importance() > weakest.importance()
                || (fact.importance() == weakest.importance()
                && fact.observedAtTick() >= weakest.observedAtTick())) {
            facts.set(weakestIndex, fact);
        }
    }

    public Optional<MemoryFact> best(String category, WorldPosition from, long nowTick) {
        Objects.requireNonNull(category, "category");
        MemoryFact best = null;
        double bestWeight = Double.MAX_VALUE;
        List<MemoryFact> facts = working.get(category);
        if (facts != null) {
            for (int i = 0; i < facts.size(); i++) {
                MemoryFact candidate = facts.get(i);
                if (candidate.isExpired(nowTick)) continue;
                double weight = weight(candidate, from, nowTick);
                if (weight < bestWeight) {
                    best = candidate;
                    bestWeight = weight;
                }
            }
        }
        for (MemoryFact candidate : persistent.values()) {
            if (!category.equals(candidate.category()) || candidate.isExpired(nowTick)) continue;
            double weight = weight(candidate, from, nowTick);
            if (weight < bestWeight) {
                best = candidate;
                bestWeight = weight;
            }
        }
        return Optional.ofNullable(best);
    }

    public List<MemoryFact> facts(String category) {
        Objects.requireNonNull(category, "category");
        List<MemoryFact> result = new ArrayList<>();
        List<MemoryFact> workingFacts = working.get(category);
        if (workingFacts != null) result.addAll(workingFacts);
        for (MemoryFact fact : persistent.values()) {
            if (category.equals(fact.category())) result.add(fact);
        }
        return List.copyOf(result);
    }

    public void forget(String category, WorldPosition position) {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(position, "position");
        List<MemoryFact> facts = working.get(category);
        if (facts != null) facts.removeIf(fact -> position.equals(fact.position()));
        persistent.entrySet().removeIf(entry ->
                category.equals(entry.getValue().category())
                        && position.equals(entry.getValue().position()));
    }

    public void forgetActor(String category, ActorId actorId) {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(actorId, "actorId");
        List<MemoryFact> facts = working.get(category);
        if (facts != null) facts.removeIf(fact -> actorId.equals(fact.subjectId()));
        persistent.entrySet().removeIf(entry -> category.equals(entry.getValue().category())
                && actorId.equals(entry.getValue().subjectId()));
    }

    public void expire(long currentTick) {
        for (List<MemoryFact> facts : working.values()) {
            facts.removeIf(fact -> fact.isExpired(currentTick));
        }
        persistent.entrySet().removeIf(entry -> entry.getValue().isExpired(currentTick));
    }

    /** Used by persistence adapters when rebuilding the domain projection from saved data. */
    public void clear() {
        working.clear();
        persistent.clear();
    }

    public int workingFactCount() {
        int count = 0;
        for (List<MemoryFact> facts : working.values()) count += facts.size();
        return count;
    }

    public int persistentFactCount() {
        return persistent.size();
    }

    private void removeWorkingDuplicate(MemoryFact fact) {
        List<MemoryFact> facts = working.get(fact.category());
        if (facts != null) facts.removeIf(existing -> sameIdentity(existing, fact));
    }

    private static boolean sameIdentity(MemoryFact left, MemoryFact right) {
        if (!left.category().equals(right.category())) return false;
        if (left.subjectId() != null || right.subjectId() != null) {
            return left.subjectId() != null && left.subjectId().equals(right.subjectId());
        }
        return left.position() != null && left.position().equals(right.position());
    }

    private void trimPersistent() {
        while (persistent.size() > MAX_PERSISTENT_FACTS) {
            Iterator<Map.Entry<FactKey, MemoryFact>> iterator = persistent.entrySet().iterator();
            Map.Entry<FactKey, MemoryFact> weakest = null;
            while (iterator.hasNext()) {
                Map.Entry<FactKey, MemoryFact> entry = iterator.next();
                if (weakest == null
                        || entry.getValue().importance() < weakest.getValue().importance()
                        || (entry.getValue().importance() == weakest.getValue().importance()
                        && entry.getValue().observedAtTick() < weakest.getValue().observedAtTick())) {
                    weakest = entry;
                }
            }
            if (weakest == null) return;
            persistent.remove(weakest.getKey());
        }
    }

    private static FactKey keyOf(MemoryFact fact) {
        return new FactKey(fact.category(), fact.subjectId(),
                fact.subjectId() == null ? fact.position() : null);
    }

    private static double weight(MemoryFact fact, WorldPosition from, long nowTick) {
        long distance = from == null || fact.position() == null
                ? 0L : from.distanceSquared(fact.position());
        double distanceCost = distance == Long.MAX_VALUE ? 1_000_000.0 : distance;
        long age = Math.max(0L, nowTick - fact.observedAtTick());
        return distanceCost / (fact.importance() + 1.0) + age / 100.0;
    }
}
