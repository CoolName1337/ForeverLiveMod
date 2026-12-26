package foreverlive.modid.domain.economy.resource;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ResourceIdTest {
    @Test
    void acceptsNamespacedIdentifiers() {
        assertEquals("minecraft:oak_log", new ResourceId("minecraft:oak_log").value());
        assertEquals("foreverlive:ores/deep_iron", new ResourceId("foreverlive:ores/deep_iron").value());
    }

    @Test
    void rejectsMalformedIdentifiers() {
        assertThrows(IllegalArgumentException.class, () -> new ResourceId("oak_log"));
        assertThrows(IllegalArgumentException.class, () -> new ResourceId("Minecraft:Oak_Log"));
        assertThrows(IllegalArgumentException.class, () -> new ResourceId("minecraft:"));
        assertThrows(IllegalArgumentException.class, () -> new ResourceId("minecraft:oak log"));
    }
}
