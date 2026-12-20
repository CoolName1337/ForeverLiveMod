package foreverlive.modid.domain.employment;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.shared.ActorId;
import java.util.Objects;
/** Immutable agreement created only after an agent accepts a valid work offer. */
public record EmploymentContract(EmploymentContractId id, WorkOfferId offerId, ActorId employer,
 ActorId employee, WorkActivityId activity, ResourceBundle compensation, long acceptedAt,
 Status status, long closedAt) {
 public enum Status { ACTIVE, COMPLETED, TERMINATED }
 public EmploymentContract {
  Objects.requireNonNull(id, "id"); Objects.requireNonNull(offerId, "offerId");
  Objects.requireNonNull(employer, "employer"); Objects.requireNonNull(employee, "employee");
  Objects.requireNonNull(activity, "activity"); Objects.requireNonNull(compensation, "compensation");
  Objects.requireNonNull(status, "status");
  if (employer.equals(employee)) throw new IllegalArgumentException("Employer and employee must differ");
  if (compensation.isEmpty()) throw new IllegalArgumentException("Compensation must be specified");
  if (acceptedAt < 0L) throw new IllegalArgumentException("acceptedAt must not be negative");
  if (status == Status.ACTIVE && closedAt != -1L) throw new IllegalArgumentException("Active contract cannot have closedAt");
  if (status != Status.ACTIVE && closedAt < acceptedAt) throw new IllegalArgumentException("Close time precedes acceptance");
 }
 public static EmploymentContract fromAcceptedOffer(WorkOffer offer, ActorId employee, long now) {
  Objects.requireNonNull(offer, "offer");
  if (!offer.canBeAcceptedBy(employee, now)) throw new IllegalStateException("Work offer is not available to this agent");
  return new EmploymentContract(EmploymentContractId.random(), offer.id(), offer.employer(), employee,
   offer.activity(), offer.compensation(), now, Status.ACTIVE, -1L);
 }
 public EmploymentContract complete(long now) { return close(Status.COMPLETED, now); }
 public EmploymentContract terminate(long now) { return close(Status.TERMINATED, now); }
 private EmploymentContract close(Status next, long now) {
  if (status != Status.ACTIVE) throw new IllegalStateException("Contract is already closed");
  if (now < acceptedAt) throw new IllegalArgumentException("Close time cannot precede acceptance");
  return new EmploymentContract(id, offerId, employer, employee, activity, compensation, acceptedAt, next, now);
 }
}
