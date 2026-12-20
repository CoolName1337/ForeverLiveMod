package foreverlive.modid.domain.employment;
import java.util.Objects;
import java.util.regex.Pattern;
/** Extensible identity of an activity; deliberately not a profession or NPC type. */
public record WorkActivityId(String value) {
 private static final Pattern VALID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
 public WorkActivityId {
  Objects.requireNonNull(value, "value"); value = value.trim();
  if (!VALID.matcher(value).matches()) throw new IllegalArgumentException("Work activity id must be namespaced");
 }
}
