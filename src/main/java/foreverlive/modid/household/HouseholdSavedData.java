package foreverlive.modid.household;
import com.mojang.serialization.Codec; import com.mojang.serialization.codecs.RecordCodecBuilder;
import foreverlive.modid.domain.household.*; import foreverlive.modid.domain.shared.ActorId;
import net.minecraft.resources.Identifier; import net.minecraft.server.MinecraftServer; import net.minecraft.world.level.saveddata.*;
import java.util.*;
/** Overworld persistence adapter with a rebuilt reverse membership index. */
public final class HouseholdSavedData extends SavedData implements HouseholdRepository {
 private record Entry(String id,String name,List<String> members){
  static final Codec<Entry> CODEC=RecordCodecBuilder.create(i->i.group(Codec.STRING.fieldOf("id").forGetter(Entry::id),Codec.STRING.fieldOf("name").forGetter(Entry::name),Codec.STRING.listOf().optionalFieldOf("members",List.of()).forGetter(Entry::members)).apply(i,Entry::new));
  static Entry from(Household h){return new Entry(h.id().toString(),h.name(),h.members().stream().map(ActorId::toString).toList());}
  Household domain(){return new Household(HouseholdId.parse(id),name,members.stream().map(ActorId::parse).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new)));}
 }
 private static final Codec<HouseholdSavedData> CODEC=Entry.CODEC.listOf().xmap(HouseholdSavedData::new,d->d.entries.values().stream().map(Entry::from).toList());
 private static final SavedDataType<HouseholdSavedData> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("forever_live","households"),HouseholdSavedData::new,CODEC,null);
 private final Map<HouseholdId,Household> entries=new LinkedHashMap<>(); private final Map<ActorId,HouseholdId> byMember=new HashMap<>();
 public HouseholdSavedData(){}
 private HouseholdSavedData(List<Entry> stored){for(Entry e:stored){Household h=e.domain();if(entries.containsKey(h.id())||findByName(h.name()).isPresent()||conflict(h,null))continue;entries.put(h.id(),h);index(h);}}
 public static HouseholdSavedData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(TYPE);}
 public boolean add(Household h){if(entries.containsKey(h.id())||findByName(h.name()).isPresent()||conflict(h,null))return false;entries.put(h.id(),h);index(h);setDirty();return true;}
 public boolean update(Household h){Household old=entries.get(h.id());if(old==null||conflict(h,h.id()))return false;Optional<Household> dup=findByName(h.name());if(dup.isPresent()&&!dup.get().id().equals(h.id()))return false;unindex(old);entries.put(h.id(),h);index(h);setDirty();return true;}
 private boolean conflict(Household h,HouseholdId ignored){for(ActorId id:h.members()){HouseholdId owner=byMember.get(id);if(owner!=null&&!owner.equals(ignored))return true;}return false;}
 private void index(Household h){for(ActorId id:h.members())byMember.put(id,h.id());}
 private void unindex(Household h){for(ActorId id:h.members())byMember.remove(id,h.id());}
 public Optional<Household> findById(HouseholdId id){return Optional.ofNullable(entries.get(id));}
 public Optional<Household> findByName(String name){if(name==null)return Optional.empty();return entries.values().stream().filter(h->h.name().equalsIgnoreCase(name.trim())).findFirst();}
 public Optional<Household> findByMember(ActorId id){if(id==null)return Optional.empty();HouseholdId h=byMember.get(id);return h==null?Optional.empty():findById(h);}
 public List<Household> findAll(){return List.copyOf(entries.values());}
}