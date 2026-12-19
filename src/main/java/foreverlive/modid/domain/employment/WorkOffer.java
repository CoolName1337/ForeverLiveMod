package foreverlive.modid.domain.employment;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.shared.ActorId;
import java.util.Objects;
import java.util.Optional;
/** A proposal, not an order. It may be public or addressed to one agent. */
public record WorkOffer(WorkOfferId id, ActorId employer, Optional<ActorId> candidate,
 WorkActivityId activity, ResourceBundle compensation, long createdAt, long expiresAt) {
 public WorkOffer {
  Objects.requireNonNull(id, "id"); Objects.requireNonNull(employer, "employer");
  candidate = Objects.requireNonNull(candidate, "candidate");
  Objects.requireNonNull(activity, "activity"); Objects.requireNonNull(compensation, "compensation");
  if (compensation.isEmpty()) throw new IllegalArgumentException("Compensation must be specified");
  if (createdAt < 0L || expiresAt <= createdAt) throw new IllegalArgumentException("Offer expiry must be after creation");
  if (candidate.filter(employer::equals).isPresent()) throw new IllegalArgumentException("An agent cannot offer work to itself");
 }
 public boolean isOpenAt(long now) { return now >= createdAt && now < expiresAt; }
 public boolean canBeAcceptedBy(ActorId actor, long now) {
  Objects.requireNonNull(actor, "actor");
  return !employer.equals(actor) && candidate.map(actor::equals).orElse(true) && isOpenAt(now);
 }
}
