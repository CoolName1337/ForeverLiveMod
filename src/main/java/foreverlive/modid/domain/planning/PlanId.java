package foreverlive.modid.domain.planning;
import java.util.Objects;
import java.util.UUID;
public record PlanId(UUID value) {
 public PlanId{Objects.requireNonNull(value);}
 public static PlanId create(){return new PlanId(UUID.randomUUID());}
 public static PlanId parse(String value){return new PlanId(UUID.fromString(value));}
 @Override public String toString(){return value.toString();}
}