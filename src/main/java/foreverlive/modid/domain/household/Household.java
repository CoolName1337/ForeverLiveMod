package foreverlive.modid.domain.household;
import foreverlive.modid.domain.shared.ActorId; import java.util.*;
/** Domestic association only; membership does not imply kinship, ownership, employment or residence. */
public final class Household {
 public static final int MAX_NAME_LENGTH=64; private final HouseholdId id; private final String name; private final Set<ActorId> members;
 public Household(HouseholdId id,String name,Set<ActorId> members){
  this.id=Objects.requireNonNull(id); this.name=Objects.requireNonNull(name).trim();
  if(this.name.isEmpty()||this.name.length()>MAX_NAME_LENGTH) throw new IllegalArgumentException("Household name must contain 1 to "+MAX_NAME_LENGTH+" characters");
  LinkedHashSet<ActorId> copy=new LinkedHashSet<>(); for(ActorId member:Objects.requireNonNull(members)) copy.add(Objects.requireNonNull(member)); this.members=Set.copyOf(copy);
 }
 public static Household create(String name){return new Household(HouseholdId.random(),name,Set.of());}
 public HouseholdId id(){return id;} public String name(){return name;} public Set<ActorId> members(){return members;}
 public Household withMember(ActorId id){Objects.requireNonNull(id); if(members.contains(id))return this; Set<ActorId> copy=new LinkedHashSet<>(members);copy.add(id);return new Household(this.id,name,copy);}
 public Household withoutMember(ActorId id){Objects.requireNonNull(id);if(!members.contains(id))return this;Set<ActorId> copy=new LinkedHashSet<>(members);copy.remove(id);return new Household(this.id,name,copy);}
}