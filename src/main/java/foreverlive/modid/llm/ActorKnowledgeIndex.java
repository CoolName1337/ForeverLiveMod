package foreverlive.modid.llm;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Bounded actor-scoped retrieval index. It stores only explicit facts and retrieves a tiny query slice. */
public final class ActorKnowledgeIndex {
    public record Fact(String id, String text, String category, long observedAt, double importance) {
        public Fact {
            if (id == null || id.isBlank() || text == null || text.isBlank()) throw new IllegalArgumentException("Fact id/text required");
            text = text.substring(0, Math.min(600, text.length()));
            category = category == null ? "general" : category.substring(0, Math.min(48, category.length()));
            importance = Math.max(0, Math.min(1, importance));
        }
    }
    private static final int MAX_FACTS_PER_ACTOR = 512;
    private final Map<String, LinkedHashMap<String, Fact>> facts = new ConcurrentHashMap<>();

    public void upsert(String actorId, Fact fact) {
        if (actorId == null || actorId.isBlank()) return;
        LinkedHashMap<String, Fact> bucket = facts.computeIfAbsent(actorId, ignored -> new LinkedHashMap<>());
        synchronized (bucket) {
            bucket.put(fact.id(), fact);
            while (bucket.size() > MAX_FACTS_PER_ACTOR) bucket.remove(bucket.keySet().iterator().next());
        }
    }
    public List<Fact> retrieve(String actorId, String query, long now, int limit) {
        LinkedHashMap<String, Fact> bucket = facts.get(actorId);
        if (bucket == null) return List.of();
        Set<String> terms = terms(query);
        synchronized (bucket) {
            return bucket.values().stream().map(f -> Map.entry(f, score(f, terms, now)))
                    .filter(e -> e.getValue() > 0).sorted(Map.Entry.<Fact, Double>comparingByValue().reversed())
                    .limit(Math.max(1, Math.min(8, limit))).map(Map.Entry::getKey).toList();
        }
    }
    private static double score(Fact fact, Set<String> terms, long now) {
        Set<String> words = terms(fact.text() + " " + fact.category());
        long overlap = terms.stream().filter(words::contains).count();
        if (overlap == 0 && !fact.category().equalsIgnoreCase("identity")) return 0;
        double ageHours = Math.max(0, now - fact.observedAt()) / 3600.0;
        return overlap * 2.0 + fact.importance() * 1.5 + 1.0 / (1.0 + ageHours / 24.0);
    }
    private static Set<String> terms(String text) {
        if (text == null) return Set.of();
        Set<String> result = new HashSet<>();
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}_]+"))
            if (word.length() > 2) result.add(word);
        return result;
    }
}
