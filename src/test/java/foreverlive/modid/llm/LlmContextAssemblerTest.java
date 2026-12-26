package foreverlive.modid.llm;

import foreverlive.modid.domain.memory.MemoryFact;
import foreverlive.modid.domain.perception.WorldPosition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LlmContextAssemblerTest {
    @Test
    void retrievesOnlyRelevantUnexpiredActorMemoryWithinBudget() {
        MemoryFact kingdom = new MemoryFact("WORLD", Set.of("Northern Kingdom", "capital is Frostkeep"),
                90, 100, 10_000, null, new WorldPosition("minecraft:overworld", 10, 64, 10));
        MemoryFact stale = new MemoryFact("SOCIAL", Set.of("yesterday met a merchant"),
                80, 10, 50, null, new WorldPosition("minecraft:overworld", 0, 64, 0));

        String context = LlmContextAssembler.assemble("actor-1", "Where is the Northern Kingdom?",
                200, "NPC: Elric; current location: 10,64,10", List.of(kingdom, stale), 900);

        assertTrue(context.contains("NPC: Elric"));
        assertTrue(context.contains("Northern Kingdom"));
        assertFalse(context.contains("yesterday met a merchant"));
        assertTrue(context.length() <= 900);
    }

    @Test
    void keepsMandatoryContextWhenNoMemoryMatches() {
        String context = LlmContextAssembler.assemble("actor-2", "unrelated query", 10,
                "NPC identity and current state", List.of(), 600);

        assertTrue(context.contains("NPC identity and current state"));
    }
}
