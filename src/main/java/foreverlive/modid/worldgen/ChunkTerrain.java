package foreverlive.modid.worldgen;

import java.util.List;

/** Immutable chunk-local terrain plan. Coordinates are absolute block coordinates. */
public final class ChunkTerrain {
    public enum Material { AIR, WATER, SOIL, STONE, IRON, COPPER, GOLD, COAL }
    private final int originX, originZ;
    private final WorldHeightProfile profile;
    private final int[] surface = new int[256];
    private final List<DepositSampler.Deposit> deposits;
    private final int firstAirSection;

    public ChunkTerrain(long seed, int chunkX, int chunkZ, WorldHeightProfile profile) {
        this.originX = Math.multiplyExact(chunkX, 16);
        this.originZ = Math.multiplyExact(chunkZ, 16);
        this.profile = java.util.Objects.requireNonNull(profile);
        GeographySampler geography = new GeographySampler(seed);
        int highest = profile.minY();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int y = profile.surfaceY(geography.sample(originX + x, originZ + z).elevation());
                surface[z * 16 + x] = y;
                highest = Math.max(highest, y);
            }
        }
        deposits = new DepositSampler(seed).candidatesForChunk(chunkX, chunkZ);
        firstAirSection = profile.firstAirSection(highest);
    }

    public int firstAirSection() { return firstAirSection; }

    public int surfaceY(int localX, int localZ) {
        if (localX < 0 || localX >= 16 || localZ < 0 || localZ >= 16)
            throw new IndexOutOfBoundsException("Outside chunk");
        return surface[localZ * 16 + localX];
    }

    public Material materialAt(int localX, int y, int localZ) {
        int top = surfaceY(localX, localZ);
        if (y < profile.minY() || y >= profile.maxYExclusive())
            throw new IndexOutOfBoundsException("Outside world");
        if (y > top) return y <= profile.seaLevel() ? Material.WATER : Material.AIR;
        if (y >= top - 2) return Material.SOIL;
        // Deposit coordinates currently use the standard sea-level datum.
        int standardY = y - profile.seaLevel() + 63;
        for (var deposit : deposits) {
            if (deposit.contains(originX + localX, standardY, originZ + localZ)) {
                return switch (deposit.mineral()) {
                    case IRON -> Material.IRON;
                    case COPPER -> Material.COPPER;
                    case GOLD -> Material.GOLD;
                    case COAL -> Material.COAL;
                };
            }
        }
        return Material.STONE;
    }
}
