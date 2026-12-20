package foreverlive.modid.domain.memory;

import foreverlive.modid.domain.perception.WorldPosition;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AgentMemoryTest {
    @Test
    void remembersAndReplacesAWorkingFactByItsDomainIdentity() {
        AgentMemory memory = new AgentMemory();
        WorldPosition position = new WorldPosition("minecraft:overworld", 12, 64, -4);
        memory.remember(new MemoryFact("BLOCKS", Set.of("CHEST"), 50, 10, 100,
                null, position));
        memory.remember(new MemoryFact("BLOCKS", Set.of("CHEST", "FOOD"), 60, 20, 120,
                null, position));

        assertEquals(1, memory.workingFactCount());
        assertEquals(Set.of("CHEST", "FOOD"), memory.facts("BLOCKS").getFirst().tags());
        assertEquals(20, memory.facts("BLOCKS").getFirst().observedAtTick());
    }

    @Test
    void promotesAndDemotesFactsWithoutKeepingTwoCopies() {
        AgentMemory memory = new AgentMemory();
        WorldPosition position = new WorldPosition("minecraft:overworld", 1, 70, 1);
        memory.remember(new MemoryFact("BLOCKS", Set.of("BED"), 95, 1, -1, null, position));
        assertEquals(1, memory.persistentFactCount());
        assertEquals(0, memory.workingFactCount());

        memory.remember(new MemoryFact("BLOCKS", Set.of("BED"), 60, 5, 50, null, position));
        assertEquals(0, memory.persistentFactCount());
        assertEquals(1, memory.workingFactCount());
    }

    @Test
    void newObservationsFreeExpiredWorkingMemoryCapacityImmediately() {
        AgentMemory memory = new AgentMemory();
        for (int i = 0; i < AgentMemory.MAX_WORKING_FACTS_PER_CATEGORY; i++) {
            memory.remember(new MemoryFact("DROP", Set.of("ITEM"), 10, 1, 5, null,
                    new WorldPosition("minecraft:overworld", i, 64, 0)));
        }

        memory.remember(new MemoryFact("DROP", Set.of("FOOD"), 70, 6, 100, null,
                new WorldPosition("minecraft:overworld", 100, 64, 0)));

        assertEquals(1, memory.workingFactCount());
        assertEquals(Set.of("FOOD"), memory.facts("DROP").getFirst().tags());
    }

    @Test
    void bestDoesNotReturnExpiredKnowledgeBeforePeriodicCleanup() {
        AgentMemory memory = new AgentMemory();
        WorldPosition position = new WorldPosition("minecraft:overworld", 0, 64, 0);
        memory.remember(new MemoryFact("BLOCKS", Set.of("FOOD"), 80, 1, 5, null, position));

        assertTrue(memory.best("BLOCKS", position, 6).isEmpty());
    }

    @Test
    void forgetActorRemovesOnlyThatActorKnowledge() {
        AgentMemory memory = new AgentMemory();
        var actor = foreverlive.modid.domain.shared.ActorId.random();
        var other = foreverlive.modid.domain.shared.ActorId.random();
        memory.remember(new MemoryFact("DROP", Set.of("FOOD"), 70, 1, 100, actor,
                new WorldPosition("minecraft:overworld", 2, 64, 2)));
        memory.remember(new MemoryFact("DROP", Set.of("FOOD"), 70, 1, 100, other,
                new WorldPosition("minecraft:overworld", 3, 64, 3)));

        memory.forgetActor("DROP", actor);

        assertEquals(1, memory.facts("DROP").size());
        assertEquals(other, memory.facts("DROP").getFirst().subjectId());
    }

    @Test
    void forgetRemovesTheFactFromTheOnlyStore() {
        AgentMemory memory = new AgentMemory();
        WorldPosition position = new WorldPosition("minecraft:overworld", 0, 64, 0);
        memory.remember(new MemoryFact("BLOCKS", Set.of("FOOD"), 95, 1, -1, null, position));

        memory.forget("BLOCKS", position);

        assertTrue(memory.facts("BLOCKS").isEmpty());
        assertEquals(0, memory.persistentFactCount());
    }
}
