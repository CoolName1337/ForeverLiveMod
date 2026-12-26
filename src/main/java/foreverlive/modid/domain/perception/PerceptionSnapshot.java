package foreverlive.modid.domain.perception;
import java.util.List;
import java.util.Objects;
/** Bounded immutable result of one perception pass. */
public record PerceptionSnapshot(long observedAtTick, List<ObservedActor> actors) {
 public static final int MAX_ACTORS=24;
 public PerceptionSnapshot {
  observedAtTick=Math.max(0L, observedAtTick);
  Objects.requireNonNull(actors, "actors");
  if (actors.size()>MAX_ACTORS) throw new IllegalArgumentException("Perception snapshot exceeds "+MAX_ACTORS+" actors");
  actors=List.copyOf(actors);
 }
 public static PerceptionSnapshot empty() { return new PerceptionSnapshot(0L, List.of()); }
 public static PerceptionSnapshot emptyAt(long tick) { return new PerceptionSnapshot(tick, List.of()); }
}
