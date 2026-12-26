package foreverlive.modid.npc.components.memory;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MemoryEntryTest {
    @Test
    void expiryIsStoredAsAnAbsoluteWorldTick() {
        MemoryEntry entry = new MemoryEntry(
                MemoryCategory.DROP,
                EnumSet.of(MemoryTag.ENTITY, MemoryTag.ITEM),
                70,
                1_000L,
                1_600L,
                null,
                UUID.randomUUID()
        );

        assertFalse(entry.isExpired(1_599L));
        assertTrue(entry.isExpired(1_601L));
        assertEquals(1_600L, entry.getExpires());
    }

    @Test
    void negativeOneMeansNoExpiry() {
        MemoryEntry entry = new MemoryEntry(
                MemoryCategory.BLOCKS,
                EnumSet.of(MemoryTag.CHEST),
                50,
                1_000L,
                -1L,
                null,
                null
        );

        assertTrue(entry.isPersistent());
        assertFalse(entry.isExpired(Long.MAX_VALUE));
    }
}
