package foreverlive.modid.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.StructureManager;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * Opt-in experimental terrain generator. Existing worlds are not modified.
 * Biome placement and feature decoration are delegated to the supplied biome source.
 */
public final class ForeverWorldChunkGenerator extends ChunkGenerator {
    public static final MapCodec<ForeverWorldChunkGenerator> CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    BiomeSource.CODEC.fieldOf("biome_source")
                            .forGetter(generator -> generator.biomeSource)
            ).apply(instance, ForeverWorldChunkGenerator::new));

    private static final WorldHeightProfile PROFILE = WorldHeightProfile.STANDARD;
    private final Map<Long, ChunkTerrain> terrainCache = new LinkedHashMap<>(128, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, ChunkTerrain> eldest) {
            return size() > 128;
        }
    };

    public ForeverWorldChunkGenerator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public static void register() {
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR,
                Identifier.fromNamespaceAndPath("forever_live", "world_genesis"), CODEC);
    }

    private static long worldSeed(RandomState randomState) {
        return randomState.getOrCreateRandomFactory(
                Identifier.fromNamespaceAndPath("forever_live", "world_genesis"))
                .at(0, 0, 0).nextLong();
    }

    private ChunkTerrain terrainForChunk(long seed, int chunkX, int chunkZ) {
        long key = ((long) chunkX << 32) ^ (chunkZ & 0xffff_ffffL);
        synchronized (terrainCache) {
            return terrainCache.computeIfAbsent(key,
                    ignored -> new ChunkTerrain(seed, chunkX, chunkZ, PROFILE));
        }
    }

    private ChunkTerrain terrainAt(long seed, int x, int z) {
        return terrainForChunk(seed, Math.floorDiv(x, 16), Math.floorDiv(z, 16));
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(
            Blender blender, RandomState randomState, StructureManager structureManager,
            ChunkAccess chunk) {
        long seed = worldSeed(randomState);
        var pos = chunk.getPos();
        ChunkTerrain terrain = terrainForChunk(seed, pos.x, pos.z);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int y = PROFILE.minY(); y < PROFILE.maxYExclusive(); y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = MinecraftTerrainAdapter.blockAt(terrain, x, y, z);
                    if (!state.isAir()) {
                        cursor.set(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
                        chunk.setBlockState(cursor, state, 0);
                    }
                }
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState randomState,
                             BiomeManager biomeManager, StructureManager structureManager,
                             ChunkAccess chunk) {
        // Cave carving is intentionally disabled until the geology/cave stage is ready.
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structureManager,
                             RandomState randomState, ChunkAccess chunk) {
        // Surface materials are already assigned by ChunkTerrain.
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion worldGenRegion) {
        // Vanilla biome decoration and spawn rules remain responsible for entities.
    }

    @Override
    public int getGenDepth() {
        return PROFILE.height();
    }

    @Override
    public int getSeaLevel() {
        return PROFILE.seaLevel();
    }

    @Override
    public int getMinY() {
        return PROFILE.minY();
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type,
                             LevelHeightAccessor heightAccessor, RandomState randomState) {
        ChunkTerrain terrain = terrainAt(worldSeed(randomState), x, z);
        int surface = terrain.surfaceY(Math.floorMod(x, 16), Math.floorMod(z, 16));
        if (type == Heightmap.Types.OCEAN_FLOOR || type == Heightmap.Types.OCEAN_FLOOR_WG) {
            return surface + 1;
        }
        return Math.max(surface, PROFILE.seaLevel()) + 1;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heightAccessor,
                                     RandomState randomState) {
        int minY = heightAccessor.getMinY();
        int height = heightAccessor.getHeight();
        BlockState[] states = new BlockState[height];
        ChunkTerrain terrain = terrainAt(worldSeed(randomState), x, z);
        int localX = Math.floorMod(x, 16);
        int localZ = Math.floorMod(z, 16);
        for (int index = 0; index < height; index++) {
            int y = minY + index;
            states[index] = y < PROFILE.minY() || y >= PROFILE.maxYExclusive()
                    ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                    : MinecraftTerrainAdapter.blockAt(terrain, localX, y, localZ);
        }
        return new NoiseColumn(minY, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState randomState, BlockPos pos) {
        info.add("ForeverLive World Genesis: seed=" + worldSeed(randomState));
        info.add("Geography: biome-aware terrain / local drainage prototype");
    }
}
