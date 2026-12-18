package foreverlive.modid.domain.agent;
import java.util.Objects;
import java.util.UUID;
/** Stable simulation identity, independent of a Minecraft Entity instance. */
public record AgentId(UUID value) {
 public AgentId { Objects.requireNonNull(value, "value"); }
 public static AgentId random() { return new AgentId(UUID.randomUUID()); }
 public static AgentId parse(String value) { return new AgentId(UUID.fromString(value)); }
 @Override public String toString() { return value.toString(); }
}
