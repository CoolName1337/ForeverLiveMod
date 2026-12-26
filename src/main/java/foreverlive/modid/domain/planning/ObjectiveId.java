package foreverlive.modid.domain.planning;
import java.util.Objects;
import java.util.UUID;
public record ObjectiveId(UUID value) {
 public ObjectiveId { Objects.requireNonNull(value,"value"); }
 public static ObjectiveId create(){return new ObjectiveId(UUID.randomUUID());}
 public static ObjectiveId parse(String value){return new ObjectiveId(UUID.fromString(value));}
 @Override public String toString(){return value.toString();}
}