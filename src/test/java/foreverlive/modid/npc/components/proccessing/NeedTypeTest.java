package foreverlive.modid.npc.components.proccessing;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NeedTypeTest {
    @Test
    void curiosityDecaysWithoutBeingPersistedAsASurvivalNeed() {
        assertFalse(NeedType.EXPLORE.isPersistent());
        assertTrue(NeedType.EXPLORE.decaysOverTime());
    }

    @Test
    void survivalNeedsRemainPersistentAndDecaying() {
        assertTrue(NeedType.HUNGER.isPersistent());
        assertTrue(NeedType.HUNGER.decaysOverTime());
    }

    @Test
    void safetyAndIdleAreNeitherPersistentNeedsNorPassiveDecayMeters() {
        assertFalse(NeedType.SAFETY.isPersistent());
        assertFalse(NeedType.SAFETY.decaysOverTime());
        assertFalse(NeedType.IDLE.isPersistent());
        assertFalse(NeedType.IDLE.decaysOverTime());
    }
}
