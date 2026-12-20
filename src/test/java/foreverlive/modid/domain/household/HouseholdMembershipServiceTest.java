package foreverlive.modid.domain.household;
import foreverlive.modid.domain.shared.ActorId; import org.junit.jupiter.api.Test; import java.util.*; import static org.junit.jupiter.api.Assertions.*;
class HouseholdMembershipServiceTest {
 @Test void joinIsIdempotentAndPrimary(){var r=new Repo();var a=Household.create("Oak");var b=Household.create("Mill");r.add(a);r.add(b);var s=new HouseholdMembershipService(r);var id=ActorId.random();assertTrue(s.join(a.id(),id));assertTrue(s.join(a.id(),id));assertFalse(s.join(b.id(),id));assertEquals(a.id(),r.findByMember(id).orElseThrow().id());}
 @Test void leaveRequiresCurrentHousehold(){var r=new Repo();var h=Household.create("Oak");r.add(h);var s=new HouseholdMembershipService(r);var id=ActorId.random();assertTrue(s.join(h.id(),id));assertFalse(s.leave(HouseholdId.random(),id));assertTrue(s.leave(h.id(),id));assertFalse(s.leave(h.id(),id));assertTrue(r.findByMember(id).isEmpty());}
 @Test void immutableAndDuplicateMembershipRejected(){var r=new Repo();var a=Household.create("Oak");var b=Household.create("Mill");var id=ActorId.random();assertTrue(r.add(a.withMember(id)));assertFalse(r.add(b.withMember(id)));assertThrows(UnsupportedOperationException.class,()->a.withMember(id).members().clear());}
 private static final class Repo implements HouseholdRepository{
  final List<Household> all=new ArrayList<>();
  public boolean add(Household h){if(findById(h.id()).isPresent()||findByName(h.name()).isPresent()||h.members().stream().anyMatch(x->findByMember(x).isPresent()))return false;all.add(h);return true;}
  public boolean update(Household h){if(h.members().stream().anyMatch(x->findByMember(x).filter(o->!o.id().equals(h.id())).isPresent()))return false;for(int i=0;i<all.size();i++)if(all.get(i).id().equals(h.id())){all.set(i,h);return true;}return false;}
  public Optional<Household> findById(HouseholdId id){return all.stream().filter(h->h.id().equals(id)).findFirst();}
  public Optional<Household> findByName(String n){return all.stream().filter(h->h.name().equalsIgnoreCase(n.trim())).findFirst();}
  public Optional<Household> findByMember(ActorId id){return all.stream().filter(h->h.members().contains(id)).findFirst();}
  public List<Household> findAll(){return List.copyOf(all);}
 }
}