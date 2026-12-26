package foreverlive.modid.worldgen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldgenCoreTest {
    @Test
    void geographyIsDeterministicForSeedAndCoordinates() {
        GeographySampler first = new GeographySampler(42L);
        GeographySampler second = new GeographySampler(42L);

        assertEquals(first.sample(-12_345, 67_890), second.sample(-12_345, 67_890));
        assertNotEquals(first.sample(-12_345, 67_890),
                new GeographySampler(43L).sample(-12_345, 67_890));
    }

    @Test
    void adjacentChunksShareTheSameBoundaryTerrain() {
        long seed = 987654321L;
        ChunkTerrain west = new ChunkTerrain(seed, -1, 4, WorldHeightProfile.STANDARD);
        ChunkTerrain east = new ChunkTerrain(seed, 0, 4, WorldHeightProfile.STANDARD);
        GeographySampler geography = new GeographySampler(seed);

        for (int z = 0; z < 16; z++) {
            int expected = WorldHeightProfile.STANDARD.surfaceY(geography.sample(0, 64 + z).elevation());
            assertEquals(expected, east.surfaceY(0, z));
            assertEquals(WorldHeightProfile.STANDARD.surfaceY(
                    geography.sample(-1, 64 + z).elevation()), west.surfaceY(15, z));
        }
    }

    @Test
    void heightProfileMapsSeaLevelAndCalculatesFirstAirSection() {
        WorldHeightProfile profile = WorldHeightProfile.STANDARD;

        assertEquals(63, profile.surfaceY(63));
        assertEquals(8, profile.firstAirSection(63));
        assertEquals(9, profile.firstAirSection(63 + 1));
        assertEquals(profile.height() / 16, profile.sectionCount());
    }

    @Test
    void rejectsInvalidHeightProfilesAndDepositShapes() {
        assertThrows(IllegalArgumentException.class,
                () -> new WorldHeightProfile(-63, 384, 63));
        assertThrows(IllegalArgumentException.class,
                () -> new WorldHeightProfile(-64, 384, 400));
        assertThrows(IllegalArgumentException.class,
                () -> new DepositSampler.Deposit(DepositSampler.Mineral.IRON,
                        0, 0, 0, 0, 4, 4));
    }

    @Test
    void depositContainsItsCenterButNotDistantPoints() {
        var deposit = new DepositSampler.Deposit(
                DepositSampler.Mineral.COPPER, 10, 20, 30, 5, 3, 7);

        assertTrue(deposit.contains(10, 20, 30));
        assertFalse(deposit.contains(16, 20, 30));
    }

    @Test
    void chunkTerrainReturnsSoilAtSurfaceAndValidatesCoordinates() {
        ChunkTerrain terrain = new ChunkTerrain(123L, 0, 0, WorldHeightProfile.STANDARD);
        int top = terrain.surfaceY(0, 0);

        assertEquals(ChunkTerrain.Material.SOIL, terrain.materialAt(0, top, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> terrain.surfaceY(16, 0));
        assertThrows(IndexOutOfBoundsException.class,
                () -> terrain.materialAt(0, WorldHeightProfile.STANDARD.maxYExclusive(), 0));
    }
}
