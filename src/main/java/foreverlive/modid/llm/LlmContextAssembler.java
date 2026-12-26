package foreverlive.modid.llm;

import foreverlive.modid.domain.memory.MemoryFact;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Builds a query-specific context slice from one actor's own memory.
 * The mandatory snapshot is never removed; optional memories are ranked and budgeted.
 */
public final class LlmContextAssembler {
    private LlmContextAssembler() { }

    public static String assemble(String actorId, String query, long nowTick,
                                  String mandatorySnapshot, Collection<MemoryFact> memories,
                                  int maxChars) {
        int budget = Math.max(512, Math.min(9_000, maxChars));
        String mandatory = clean(mandatorySnapshot, Math.min(2_400, budget));
        StringBuilder result = new StringBuilder(mandatory);
        int remaining = budget - result.length();

        ActorKnowledgeIndex index = new ActorKnowledgeIndex();
        if (memories != null) {
            int sequence = 0;
            for (MemoryFact fact : memories) {
                if (fact == null || fact.isExpired(nowTick)) continue;
                StringBuilder description = new StringBuilder(fact.category());
                if (!fact.tags().isEmpty()) description.append(": ").append(String.join(", ", fact.tags()));
                if (fact.position() != null) {
                    description.append(" at ").append(fact.position().dimension()).append(' ')
                            .append(fact.position().x()).append(',')
                            .append(fact.position().y()).append(',')
                            .append(fact.position().z());
                }
                index.upsert(actorId, new ActorKnowledgeIndex.Fact(
                        "memory-" + sequence++, description.toString(), fact.category(),
                        fact.observedAtTick(), fact.importance() / 100.0));
            }
        }

        List<ActorKnowledgeIndex.Fact> selected = index.retrieve(actorId, query, nowTick, 6);
        for (ActorKnowledgeIndex.Fact fact : selected) {
            String line = "\nKnown " + fact.text();
            if (line.length() > remaining) continue;
            result.append(line);
            remaining -= line.length();
        }
        return result.toString();
    }

    private static String clean(String value, int limit) {
        if (value == null || value.isBlank()) return "No mandatory context available.";
        String normalized = value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ").trim();
        return normalized.substring(0, Math.min(limit, normalized.length()));
    }
}
