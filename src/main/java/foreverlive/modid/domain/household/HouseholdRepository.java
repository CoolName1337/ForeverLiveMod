package foreverlive.modid.domain.household;
import foreverlive.modid.domain.shared.ActorId; import java.util.*;
/** Persistence port for household aggregates. */
public interface HouseholdRepository {
 boolean add(Household household); boolean update(Household household);
 Optional<Household> findById(HouseholdId id); Optional<Household> findByName(String name);
 Optional<Household> findByMember(ActorId member); List<Household> findAll();
}