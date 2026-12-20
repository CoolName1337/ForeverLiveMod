package foreverlive.modid.domain.intent;
import foreverlive.modid.domain.shared.ActorId;
import java.util.*;
/** Agent-owned collection of durable intentions with deduplication and lifecycle rules. */
public final class IntentBoard {
 private final Map<IntentId, Intent> intents = new LinkedHashMap<>();
 public Optional<Intent> find(IntentId id) { return Optional.ofNullable(intents.get(Objects.requireNonNull(id))); }
 public List<Intent> all() { return intents.values().stream().sorted(Comparator.comparingLong(Intent::createdAt).thenComparing(i -> i.id().toString())).toList(); }
 public List<Intent> active() { return intents.values().stream().filter(i -> i.status() == IntentStatus.ACTIVE)
  .sorted(Comparator.comparingDouble(Intent::motivation).reversed().thenComparingLong(Intent::createdAt)).toList(); }
 /** Reuses an existing non-terminal intent of the same kind and desired outcome. */
 public Intent raise(Intent candidate) {
  Objects.requireNonNull(candidate);
  if (candidate.status() != IntentStatus.ACTIVE) throw new IllegalArgumentException("New intents must start ACTIVE");
  if (intents.containsKey(candidate.id())) throw new IllegalArgumentException("Duplicate intent id: " + candidate.id());
  Optional<Intent> existing = intents.values().stream().filter(i -> !i.status().isTerminal())
   .filter(i -> i.ownerId().equals(candidate.ownerId()) && i.kind().equals(candidate.kind())
    && i.desiredOutcome().equals(candidate.desiredOutcome())).findFirst();
  if (existing.isPresent()) {
   Intent current = existing.get();
   Intent refreshed = current.withMotivation(Math.max(current.motivation(), candidate.motivation()), candidate.reason(), candidate.updatedAt());
   intents.put(refreshed.id(), refreshed); return refreshed;
  }
  intents.put(candidate.id(), candidate); return candidate;
 }
 public Intent transition(IntentId id, IntentStatus next, long now) {
  Intent updated = require(id).withStatus(next, now); intents.put(id, updated); return updated;
 }
 public Intent updateMotivation(IntentId id, float value, String reason, long now) {
  Intent updated = require(id).withMotivation(value, reason, now); intents.put(id, updated); return updated;
 }
 public List<Intent> expireAt(long now) {
  List<Intent> expired = new ArrayList<>();
  for (Intent intent : List.copyOf(intents.values())) if (intent.isExpiredAt(now)) {
   Intent updated = intent.withStatus(IntentStatus.EXPIRED, now); intents.put(updated.id(), updated); expired.add(updated);
  }
  return List.copyOf(expired);
 }
 public void restore(List<Intent> snapshot) {
  Objects.requireNonNull(snapshot); Map<IntentId, Intent> restored = new LinkedHashMap<>();
  for (Intent intent : snapshot) if (restored.putIfAbsent(intent.id(), Objects.requireNonNull(intent)) != null)
   throw new IllegalArgumentException("Duplicate intent id: " + intent.id());
  intents.clear(); intents.putAll(restored);
 }
 private Intent require(IntentId id) {
  Intent intent = intents.get(Objects.requireNonNull(id));
  if (intent == null) throw new IllegalArgumentException("Unknown intent: " + id); return intent;
 }
}
