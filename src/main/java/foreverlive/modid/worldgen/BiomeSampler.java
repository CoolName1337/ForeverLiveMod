package foreverlive.modid.worldgen;

/**
 * Deterministic climate-to-biome classification. This is a domain model, not
 * Minecraft's registered biome source; the adapter can map these regions later.
 */
public final class BiomeSampler {
    public enum Biome {
        OCEAN, BEACH, PLAINS, FOREST, TAIGA, TUNDRA,
        DESERT, SAVANNA, SWAMP, MOUNTAINS, SNOWY_MOUNTAINS
    }

    private final GeographySampler geography;

    public BiomeSampler(long seed) {
        this.geography = new GeographySampler(seed);
    }

    public Biome sample(int x, int z, int seaLevel) {
        return classify(geography.sample(x, z), seaLevel);
    }

    public static Biome classify(GeographySampler.Column column, int seaLevel) {
        double height = column.elevation() - 63.0 + seaLevel;
        double temperature = column.temperature();
        double moisture = column.moisture();

        if (height < seaLevel - 4) return Biome.OCEAN;
        if (height <= seaLevel + 3 && column.continentality() > -0.05) return Biome.BEACH;
        if (height > seaLevel + 82) {
            return temperature < 3 ? Biome.SNOWY_MOUNTAINS : Biome.MOUNTAINS;
        }
        if (moisture > 0.84 && height < seaLevel + 10) return Biome.SWAMP;
        if (temperature < -1) return Biome.TUNDRA;
        if (temperature < 6 && moisture > 0.28) return Biome.TAIGA;
        if (temperature > 19 && moisture < 0.27) return Biome.DESERT;
        if (temperature > 17 && moisture < 0.48) return Biome.SAVANNA;
        if (moisture > 0.56) return Biome.FOREST;
        return Biome.PLAINS;
    }
}
