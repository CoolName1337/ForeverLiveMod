package foreverlive.modid.worldgen;

/** Experimental domain height profiles; engine compatibility is validated separately. */
public record WorldHeightProfile(int minY, int height, int seaLevel) {
    public static final WorldHeightProfile STANDARD = new WorldHeightProfile(-64, 384, 63);
    public static final WorldHeightProfile EXTENDED = new WorldHeightProfile(-256, 1024, 0);
    public static final WorldHeightProfile TALL = new WorldHeightProfile(-512, 2048, 0);

    public WorldHeightProfile {
        if (height <= 0 || height > 2048 || height % 16 != 0 || minY % 16 != 0)
            throw new IllegalArgumentException("Invalid section-aligned height");
        int top = Math.addExact(minY, height);
        if (seaLevel < minY || seaLevel >= top)
            throw new IllegalArgumentException("Sea level outside world");
    }

    public int maxYExclusive() { return minY + height; }
    public int sectionCount() { return height / 16; }

    /** Map the initial sampler's sea-relative elevation into this profile. */
    public int surfaceY(double elevation) {
        if (!Double.isFinite(elevation)) throw new IllegalArgumentException("Non-finite elevation");
        return (int) Math.clamp(Math.floor(elevation - 63 + seaLevel),
                (double) minY, (double) maxYExclusive() - 1);
    }

    /** First section wholly above both terrain and water, for a column's highest solid block. */
    public int firstAirSection(int highestSolidY) {
        if (highestSolidY < minY || highestSolidY >= maxYExclusive())
            throw new IllegalArgumentException("Surface outside world");
        return Math.min(sectionCount(), Math.floorDiv(Math.max(highestSolidY, seaLevel) - minY, 16) + 1);
    }
}
