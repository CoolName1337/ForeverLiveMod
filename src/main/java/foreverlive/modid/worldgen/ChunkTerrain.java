package foreverlive.modid.worldgen;

import java.util.List;

/** Immutable chunk-local terrain plan. Coordinates are absolute block coordinates. */
public final class ChunkTerrain {
    public enum Material { AIR, WATER, GRASS, SAND, MUD, SNOW, SOIL, STONE, BEDROCK, IRON, COPPER, GOLD, COAL }

    private final int originX, originZ;
    private final WorldHeightProfile profile;
    private final int[] surface = new int[256];
    private final BiomeSampler.Biome[] biomes = new BiomeSampler.Biome[256];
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
                int index = z * 16 + x;
                GeographySampler.Column column = geography.sample(originX + x, originZ + z);
                int y = profile.surfaceY(column.elevation());
                surface[index] = y;
                biomes[index] = BiomeSampler.classify(column, profile.seaLevel());
                highest = Math.max(highest, y);
            }
        }
        deposits = new DepositSampler(seed).candidatesForChunk(chunkX, chunkZ);
        firstAirSection = profile.firstAirSection(highest);
    }

    public int firstAirSection() { return firstAirSection; }

    public int surfaceY(int localX, int localZ) {
        return surface[index(localX, localZ)];
    }

    public BiomeSampler.Biome biomeAt(int localX, int localZ) {
        return biomes[index(localX, localZ)];
    }

    public Material materialAt(int localX, int y, int localZ) {
        int index = index(localX, localZ);
        if (y < profile.minY() || y >= profile.maxYExclusive())
            throw new IndexOutOfBoundsException("Outside world");
        if (y == profile.minY()) return Material.BEDROCK;
        int top = surface[index];
        if (y > top) return y <= profile.seaLevel() ? Material.WATER : Material.AIR;

        BiomeSampler.Biome biome = biomes[index];
        if (y == top) {
            return switch (biome) {
                case OCEAN, BEACH, DESERT -> Material.SAND;
                case SWAMP -> Material.MUD;
                case SNOWY_MOUNTAINS, TUNDRA -> Material.SNOW;
                default -> Material.GRASS;
            };
        }
        if ((biome == BiomeSampler.Biome.BEACH || biome == BiomeSampler.Biome.DESERT)
                && y >= top - 4) return Material.SAND;
        if (y >= top - 3) return Material.SOIL;

        // Deposits use the original sampler's sea-level datum (Y=63).
        int standardY = y - profile.seaLevel() + 63;
        for (DepositSampler.Deposit deposit : deposits) {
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

    private static int index(int localX, int localZ) {
        if (localX < 0 || localX >= 16 || localZ < 0 || localZ >= 16)
            throw new IndexOutOfBoundsException("Outside chunk");
        return localZ * 16 + localX;
    }
}
