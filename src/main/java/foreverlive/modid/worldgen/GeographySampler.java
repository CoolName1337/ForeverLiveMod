package foreverlive.modid.worldgen;

/** Pure, thread-safe experimental geography sampler. No Minecraft dependencies. */
public final class GeographySampler {
    private final long seed;
    public GeographySampler(long seed) { this.seed = seed; }

    public record Column(double elevation, double temperature, double moisture, double continentality) {}

    public Column sample(int x, int z) {
        double continent = noise(x / 120000.0, z / 120000.0, 1)
                + 0.35 * noise(x / 35000.0, z / 35000.0, 2) - 0.12;
        double ridge = 1 - Math.abs(noise(x / 18000.0, z / 18000.0, 3));
        double hills = noise(x / 1800.0, z / 1800.0, 4);
        double elevation = 63 + continent * 100
                + Math.max(0, continent) * ridge * ridge * 100 + hills * 8;
        double temperature = 24 - Math.min(45, Math.abs((double) z) / 18000)
                - Math.max(0, elevation - 63) * 0.0065;
        double moisture = Math.clamp(0.5 + noise(x / 25000.0, z / 25000.0, 5) * 0.45, 0, 1);
        return new Column(elevation, temperature, moisture, continent);
    }

    private double noise(double x, double z, long salt) {
        long ix = (long) Math.floor(x), iz = (long) Math.floor(z);
        double u = smooth(x - ix), v = smooth(z - iz);
        return lerp(lerp(value(ix, iz, salt), value(ix + 1, iz, salt), u),
                lerp(value(ix, iz + 1, salt), value(ix + 1, iz + 1, salt), u), v);
    }
    private static double smooth(double t) { return t*t*(3-2*t); }
    private static double lerp(double a, double b, double t) { return a+(b-a)*t; }
    private double value(long x, long z, long salt) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL) ^ salt;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53 * 2 - 1;
    }
}
