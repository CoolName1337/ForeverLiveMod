package foreverlive.modid.domain.household;
import foreverlive.modid.domain.shared.ActorId; import java.util.*;
/** Coordinates one primary household membership without controlling agent behaviour. */
public final class HouseholdMembershipService {
 private final HouseholdRepository households;
 public HouseholdMembershipService(HouseholdRepository households){this.households=Objects.requireNonNull(households);}
 public boolean join(HouseholdId householdId,ActorId memberId){
  Objects.requireNonNull(householdId);Objects.requireNonNull(memberId);Optional<Household> target=households.findById(householdId);if(target.isEmpty())return false;
  Optional<Household> current=households.findByMember(memberId);if(current.isPresent())return current.get().id().equals(householdId);
  return households.update(target.get().withMember(memberId));
 }
 public boolean leave(HouseholdId householdId,ActorId memberId){
  Objects.requireNonNull(householdId);Objects.requireNonNull(memberId);Optional<Household> current=households.findByMember(memberId);
  if(current.isEmpty()||!current.get().id().equals(householdId))return false;return households.update(current.get().withoutMember(memberId));
 }
}