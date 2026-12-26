package foreverlive.modid.worldgen;

/**
 * Local D8 drainage estimate. It provides a deterministic downhill direction
 * and runoff potential; basin accumulation, lakes and river carving are later stages.
 */
public final class HydrologySampler {
    private static final int LOOKAHEAD_BLOCKS = 64;
    private static final int[][] NEIGHBOURS = {
            {0, -1}, {1, -1}, {1, 0}, {1, 1},
            {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}
    };

    public record Flow(int downstreamX, int downstreamZ, double downstreamElevation,
                       double slope, double runoffPotential, boolean sink) {}

    private final GeographySampler geography;

    public HydrologySampler(long seed) {
        this.geography = new GeographySampler(seed);
    }

    public Flow sample(int x, int z) {
        GeographySampler.Column origin = geography.sample(x, z);
        double lowestElevation = origin.elevation();
        int downstreamX = x;
        int downstreamZ = z;

        for (int[] direction : NEIGHBOURS) {
            int candidateX = Math.addExact(x, direction[0] * LOOKAHEAD_BLOCKS);
            int candidateZ = Math.addExact(z, direction[1] * LOOKAHEAD_BLOCKS);
            double candidateElevation = geography.sample(candidateX, candidateZ).elevation();
            if (candidateElevation < lowestElevation) {
                lowestElevation = candidateElevation;
                downstreamX = candidateX;
                downstreamZ = candidateZ;
            }
        }

        boolean sink = downstreamX == x && downstreamZ == z;
        double distance = sink ? 0.0 : Math.hypot(downstreamX - (double) x, downstreamZ - (double) z);
        double slope = sink ? 0.0 : (origin.elevation() - lowestElevation) / distance;
        double thermalRainFactor = 0.65 + Math.clamp((origin.temperature() + 10.0) / 40.0, 0.0, 1.0) * 0.35;
        double runoff = origin.moisture() * thermalRainFactor;

        return new Flow(downstreamX, downstreamZ, lowestElevation, slope, runoff, sink);
    }
}
