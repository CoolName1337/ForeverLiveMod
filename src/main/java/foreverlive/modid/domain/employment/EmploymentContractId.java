package foreverlive.modid.domain.employment;
import java.util.Objects;
import java.util.UUID;
/** Stable identity of an accepted employment agreement. */
public record EmploymentContractId(UUID value) {
 public EmploymentContractId { Objects.requireNonNull(value, "value"); }
 public static EmploymentContractId random() { return new EmploymentContractId(UUID.randomUUID()); }
 @Override public String toString() { return value.toString(); }
}
