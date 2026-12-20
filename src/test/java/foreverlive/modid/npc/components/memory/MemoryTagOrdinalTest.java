package foreverlive.modid.npc.components.memory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MemoryTagOrdinalTest {
    @Test
    void newTagsMustBeAppendedToPreservePersistedBitmaskOrdinals() {
        assertEquals(17, MemoryTag.HEARD.ordinal());
        assertEquals(18, MemoryTag.BERRY_BUSH.ordinal());
    }
}
