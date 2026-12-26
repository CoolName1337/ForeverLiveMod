package foreverlive.modid.worldgen;

/** Experimental bounded-cost ore body sampling, independent of Minecraft. */
public final class DepositSampler {
    public enum Mineral { IRON, COPPER, GOLD, COAL }
    private static final int CELL = 256;
    private static final Mineral[] MINERALS = Mineral.values();
    private final long seed;
    public DepositSampler(long seed) { this.seed = seed; }

    public record Deposit(Mineral mineral, int x, int y, int z,
                          int radiusX, int radiusY, int radiusZ) {
        public Deposit {
            java.util.Objects.requireNonNull(mineral, "mineral");
            if (radiusX <= 0 || radiusY <= 0 || radiusZ <= 0) {
                throw new IllegalArgumentException("Deposit radii must be positive");
            }
        }

        public boolean contains(int bx, int by, int bz) {
            // Cheap integer AABB rejection avoids three divisions for most block queries.
            if (Math.abs((long) bx - x) > radiusX
                    || Math.abs((long) by - y) > radiusY
                    || Math.abs((long) bz - z) > radiusZ) return false;
            double dx = ((double) bx - x) / radiusX;
            double dy = ((double) by - y) / radiusY;
            double dz = ((double) bz - z) / radiusZ;
            return dx * dx + dy * dy + dz * dz <= 1.0;
        }
    }

    /** At most one candidate per cell. Null means no deposit. */
    public Deposit candidate(int cx, int cz) {
        long h = mix(seed ^ ((long) cx * 0x9E3779B97F4A7C15L)
                ^ ((long) cz * 0xC2B2AE3D27D4EB4FL));
        if ((h & 3) != 0) return null;
        Mineral mineral = MINERALS[(int)((h >>> 2) & 3)];
        int x = cx * CELL + (int)((h >>> 8) & 255);
        int z = cz * CELL + (int)((h >>> 16) & 255);
        int y = switch (mineral) {
            case COAL -> 20 + (int)((h >>> 24) & 31);
            case COPPER -> -8 + (int)((h >>> 24) & 31);
            case IRON -> -32 + (int)((h >>> 24) & 31);
            case GOLD -> -48 + (int)((h >>> 24) & 15);
        };
        return new Deposit(mineral, x, y, z, 12 + (int)((h >>> 32) & 31),
                mineral == Mineral.COAL ? 3 : 6,
                12 + (int)((h >>> 40) & 31));
    }

    /** Include neighboring cells so deposits cross region and chunk boundaries. */
    public java.util.List<Deposit> candidatesForChunk(int chunkX, int chunkZ) {
        int cx = Math.floorDiv(chunkX, CELL / 16);
        int cz = Math.floorDiv(chunkZ, CELL / 16);
        var result = new java.util.ArrayList<Deposit>(9);
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                Deposit deposit = candidate(cx + dx, cz + dz);
                if (deposit != null && intersectsChunk(deposit, chunkX, chunkZ)) result.add(deposit);
            }
        }
        return java.util.List.copyOf(result);
    }

    private static boolean intersectsChunk(Deposit deposit, int chunkX, int chunkZ) {
        long minX = (long) chunkX * 16;
        long minZ = (long) chunkZ * 16;
        return (long) deposit.x() + deposit.radiusX() >= minX
                && (long) deposit.x() - deposit.radiusX() <= minX + 15
                && (long) deposit.z() + deposit.radiusZ() >= minZ
                && (long) deposit.z() - deposit.radiusZ() <= minZ + 15;
    }

    private static long mix(long h) {
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}
