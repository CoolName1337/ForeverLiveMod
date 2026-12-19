package foreverlive.modid.domain.household;
import java.util.Objects; import java.util.UUID;
/** Stable household identity independent of names and runtime entities. */
public record HouseholdId(UUID value) {
 public HouseholdId { Objects.requireNonNull(value,"value"); }
 public static HouseholdId random(){return new HouseholdId(UUID.randomUUID());}
 public static HouseholdId parse(String value){return new HouseholdId(UUID.fromString(value));}
 @Override public String toString(){return value.toString();}
}