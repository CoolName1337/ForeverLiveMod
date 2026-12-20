package foreverlive.modid.domain.perception;
import java.util.Objects;
/** Dimension-qualified block position independent of Minecraft runtime classes. */
public record WorldPosition(String dimension, int x, int y, int z) {
 public WorldPosition {
  Objects.requireNonNull(dimension, "dimension");
  if (dimension.isBlank()) throw new IllegalArgumentException("dimension must not be blank");
 }
 public long distanceSquared(WorldPosition other) {
  Objects.requireNonNull(other, "other");
  if (!dimension.equals(other.dimension)) return Long.MAX_VALUE;
  long dx=(long)x-other.x, dy=(long)y-other.y, dz=(long)z-other.z;
  return dx*dx+dy*dy+dz*dz;
 }
}
