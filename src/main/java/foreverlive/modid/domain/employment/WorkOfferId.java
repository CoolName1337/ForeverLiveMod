package foreverlive.modid.domain.employment;
import java.util.Objects;
import java.util.UUID;
/** Stable identity for one concrete offer of work. */
public record WorkOfferId(UUID value) {
 public WorkOfferId { Objects.requireNonNull(value, "value"); }
 public static WorkOfferId random() { return new WorkOfferId(UUID.randomUUID()); }
 public static WorkOfferId parse(String value) { return new WorkOfferId(UUID.fromString(value)); }
 @Override public String toString() { return value.toString(); }
}
