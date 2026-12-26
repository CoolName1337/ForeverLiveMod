package foreverlive.modid.domain.intent;
import java.util.Objects;
import java.util.UUID;
/** Stable identity for one agent intention. */
public record IntentId(UUID value) {
 public IntentId { Objects.requireNonNull(value, "value"); }
 public static IntentId create() { return new IntentId(UUID.randomUUID()); }
 public static IntentId parse(String value) { return new IntentId(UUID.fromString(value)); }
 @Override public String toString() { return value.toString(); }
}
