package foreverlive.modid.domain.intent;
import foreverlive.modid.domain.shared.ActorId;
import java.util.Objects;
/** Durable desired outcome held by an agent. It describes motivation, not an executable command. */
public record Intent(IntentId id, ActorId ownerId, String kind, String desiredOutcome, String reason,
 float motivation, long createdAt, long expiresAt, IntentStatus status, long updatedAt) {
 public Intent {
  Objects.requireNonNull(id, "id"); Objects.requireNonNull(ownerId, "ownerId");
  kind = required(kind, "kind"); desiredOutcome = required(desiredOutcome, "desiredOutcome");
  reason = Objects.requireNonNullElse(reason, "").trim();
  motivation = Float.isFinite(motivation) ? Math.clamp(motivation, 0.0f, 100.0f) : 0.0f;
  createdAt = Math.max(0L, createdAt); expiresAt = expiresAt <= 0L ? 0L : Math.max(createdAt, expiresAt);
  Objects.requireNonNull(status, "status"); updatedAt = Math.max(createdAt, updatedAt);
 }
 public static Intent create(ActorId owner, String kind, String outcome, String reason, float motivation, long now, long expiresAt) {
  return new Intent(IntentId.create(), owner, kind, outcome, reason, motivation, now, expiresAt, IntentStatus.ACTIVE, now);
 }
 public boolean isExpiredAt(long now) { return !status.isTerminal() && expiresAt > 0L && now >= expiresAt; }
 public Intent withStatus(IntentStatus next, long now) {
  if (status.isTerminal()) throw new IllegalStateException("Terminal intent cannot transition");
  return new Intent(id, ownerId, kind, desiredOutcome, reason, motivation, createdAt, expiresAt, Objects.requireNonNull(next), now);
 }
 public Intent withMotivation(float next, String nextReason, long now) {
  if (status.isTerminal()) throw new IllegalStateException("Terminal intent cannot be changed");
  return new Intent(id, ownerId, kind, desiredOutcome, nextReason, next, createdAt, expiresAt, status, now);
 }
 private static String required(String value, String name) {
  Objects.requireNonNull(value, name); String normalized = value.trim();
  if (normalized.isEmpty()) throw new IllegalArgumentException(name + " must not be blank"); return normalized;
 }
}
