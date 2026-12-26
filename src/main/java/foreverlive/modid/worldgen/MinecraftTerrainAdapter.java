package foreverlive.modid.worldgen;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Block-state boundary between the geography domain and Minecraft. */
public final class MinecraftTerrainAdapter {
    private MinecraftTerrainAdapter() {}

    public static BlockState blockAt(ChunkTerrain terrain, int x, int y, int z) {
        return switch (terrain.materialAt(x, y, z)) {
            case AIR -> Blocks.AIR.defaultBlockState();
            case WATER -> Blocks.WATER.defaultBlockState();
            case GRASS -> Blocks.GRASS_BLOCK.defaultBlockState();
            case SAND -> Blocks.SAND.defaultBlockState();
            case MUD -> Blocks.MUD.defaultBlockState();
            case SNOW -> Blocks.SNOW_BLOCK.defaultBlockState();
            case SOIL -> Blocks.DIRT.defaultBlockState();
            case STONE -> Blocks.STONE.defaultBlockState();
            case BEDROCK -> Blocks.BEDROCK.defaultBlockState();
            case IRON -> Blocks.IRON_ORE.defaultBlockState();
            case COPPER -> Blocks.COPPER_ORE.defaultBlockState();
            case GOLD -> Blocks.GOLD_ORE.defaultBlockState();
            case COAL -> Blocks.COAL_ORE.defaultBlockState();
        };
    }
}
