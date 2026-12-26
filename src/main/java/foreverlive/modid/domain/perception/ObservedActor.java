package foreverlive.modid.domain.perception;
import foreverlive.modid.domain.shared.ActorId;
import java.util.Objects;
import java.util.Set;
/** Immutable semantic observation. Capabilities are composable labels, not actor-kind classification. */
public record ObservedActor(ActorId id, WorldPosition position, double distanceSquared, Set<String> capabilities) {
 public ObservedActor {
  Objects.requireNonNull(id, "id");
  Objects.requireNonNull(position, "position");
  if (!Double.isFinite(distanceSquared) || distanceSquared < 0.0) distanceSquared=0.0;
  capabilities=Set.copyOf(Objects.requireNonNull(capabilities, "capabilities"));
 }
 public boolean hasCapability(String capability) {
  return capabilities.contains(Objects.requireNonNull(capability, "capability"));
 }
}
