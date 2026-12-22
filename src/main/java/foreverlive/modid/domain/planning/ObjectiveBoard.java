package foreverlive.modid.domain.planning;
import foreverlive.modid.domain.shared.ActorId;
import java.util.*;
/** One agent's objectives; no global board or implicit sharing. */
public final class ObjectiveBoard {
 private final Map<ObjectiveId,Objective> objectives=new LinkedHashMap<>();
 public Optional<Objective> find(ObjectiveId id){return Optional.ofNullable(objectives.get(Objects.requireNonNull(id)));}
 public List<Objective> all(){return objectives.values().stream().sorted(Comparator.comparingLong(Objective::createdAt).thenComparing(o->o.id().toString())).toList();}
 public List<Objective> childrenOf(ObjectiveId parent){return objectives.values().stream().filter(o->Objects.equals(o.parentId(),parent)).toList();}
 public List<Objective> roots(){return objectives.values().stream().filter(o->o.parentId()==null).toList();}
 public List<Objective> active(){return objectives.values().stream().filter(o->o.status()==ObjectiveStatus.ACTIVE)
  .sorted(Comparator.comparingDouble(Objective::priority).reversed().thenComparingLong(Objective::createdAt)).toList();}
 /** Deduplicates equivalent non-terminal objectives for the same owner and parent. */
 public Objective raise(Objective candidate){
  Objects.requireNonNull(candidate); if(objectives.containsKey(candidate.id()))throw new IllegalArgumentException("Duplicate objective id");
  if(candidate.parentId()!=null){
   Objective parent=objectives.get(candidate.parentId());
   if(parent==null)throw new IllegalArgumentException("Parent objective is not on this agent's board");
   if(!parent.ownerId().equals(candidate.ownerId()))throw new IllegalArgumentException("Parent objective belongs to another agent");
   if(parent.status().isTerminal())throw new IllegalStateException("Cannot add a child to a terminal objective");
  }
  Optional<Objective> existing=objectives.values().stream().filter(o->!o.status().isTerminal())
   .filter(o->o.ownerId().equals(candidate.ownerId())&&Objects.equals(o.parentId(),candidate.parentId())
    &&o.desiredOutcome().equals(candidate.desiredOutcome())).findFirst();
  if(existing.isEmpty()){objectives.put(candidate.id(),candidate);return candidate;}
  Objective current=existing.get(); Objective revised=current.revise(candidate.rationale(),candidate.priority(),candidate.reviewAt(),candidate.updatedAt());
  objectives.put(revised.id(),revised);return revised;
 }
 public Objective transition(ObjectiveId id,ObjectiveStatus next,long now){
  Objective updated=require(id).withStatus(next,now);objectives.put(id,updated);return updated;
 }
 public List<Objective> reviewDueAt(long now){return objectives.values().stream().filter(o->o.isReviewDue(now)).toList();}
 public void restore(List<Objective> snapshot){
  Objects.requireNonNull(snapshot);Map<ObjectiveId,Objective> restored=new LinkedHashMap<>();
  for(Objective o:snapshot)if(restored.putIfAbsent(o.id(),Objects.requireNonNull(o))!=null)throw new IllegalArgumentException("Duplicate objective id: "+o.id());
  objectives.clear();objectives.putAll(restored);
 }
 private Objective require(ObjectiveId id){Objective o=objectives.get(Objects.requireNonNull(id));if(o==null)throw new IllegalArgumentException("Unknown objective: "+id);return o;}
}