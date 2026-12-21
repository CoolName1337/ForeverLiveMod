package foreverlive.modid.llm;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bounded actor-scoped retrieval index. It stores explicit facts and retrieves a tiny query slice.
 * Timestamps are Minecraft game ticks, not wall-clock seconds.
 */
public final class ActorKnowledgeIndex {
    public record Fact(String id, String text, String category, long observedAt, double importance) {
        public Fact {
            if (id == null || id.isBlank() || text == null || text.isBlank())
                throw new IllegalArgumentException("Fact id/text required");
            text = text.substring(0, Math.min(600, text.length()));
            category = category == null ? "general"
                    : category.substring(0, Math.min(48, category.length()));
            importance = Math.max(0, Math.min(1, importance));
            observedAt = Math.max(0L, observedAt);
        }
    }

    private static final int MAX_FACTS_PER_ACTOR = 512;
    private final Map<String, LinkedHashMap<String, Fact>> facts = new ConcurrentHashMap<>();

    public void upsert(String actorId, Fact fact) {
        if (actorId == null || actorId.isBlank() || fact == null) return;
        LinkedHashMap<String, Fact> bucket =
                facts.computeIfAbsent(actorId, ignored -> new LinkedHashMap<>());
        synchronized (bucket) {
            bucket.put(fact.id(), fact);
            while (bucket.size() > MAX_FACTS_PER_ACTOR)
                bucket.remove(bucket.keySet().iterator().next());
        }
    }

    public List<Fact> retrieve(String actorId, String query, long nowTick, int limit) {
        LinkedHashMap<String, Fact> bucket = facts.get(actorId);
        if (bucket == null || limit <= 0) return List.of();
        Set<String> terms = terms(query);
        synchronized (bucket) {
            return bucket.values().stream()
                    .map(fact -> Map.entry(fact, score(fact, terms, nowTick)))
                    .filter(entry -> entry.getValue() > 0)
                    .sorted(Map.Entry.<Fact, Double>comparingByValue().reversed())
                    .limit(Math.min(8, limit))
                    .map(Map.Entry::getKey)
                    .toList();
        }
    }

    public void forgetActor(String actorId) {
        if (actorId != null) facts.remove(actorId);
    }

    public int factCount(String actorId) {
        LinkedHashMap<String, Fact> bucket = facts.get(actorId);
        if (bucket == null) return 0;
        synchronized (bucket) { return bucket.size(); }
    }

    private static double score(Fact fact, Set<String> queryTerms, long nowTick) {
        Set<String> words = terms(fact.text() + " " + fact.category());
        long overlap = queryTerms.stream().filter(words::contains).count();
        if (overlap == 0 && !fact.category().equalsIgnoreCase("identity")) return 0;
        // 72,000 Minecraft ticks are one in-game hour at 20 TPS.
        double ageHours = Math.max(0L, nowTick - fact.observedAt()) / 72_000.0;
        return overlap * 2.0 + fact.importance() * 1.5
                + 1.0 / (1.0 + ageHours / 24.0);
    }

    private static Set<String> terms(String text) {
        if (text == null) return Set.of();
        Set<String> result = new HashSet<>();
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}_]+"))
            if (word.length() > 2) result.add(word);
        return result;
    }
}
