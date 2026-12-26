package foreverlive.modid.domain.planning;
import java.util.*;
/** Candidate strategies owned by one agent; several plans may compete for one objective. */
public final class PlanBoard{
 private final Map<PlanId,Plan> plans=new LinkedHashMap<>();
 public Optional<Plan> find(PlanId id){return Optional.ofNullable(plans.get(Objects.requireNonNull(id)));}
 public List<Plan> all(){return plans.values().stream().sorted(Comparator.comparingLong(Plan::createdAt).thenComparing(p->p.id().toString())).toList();}
 public List<Plan> forObjective(ObjectiveId id){return plans.values().stream().filter(p->p.objectiveId().equals(id)).toList();}
 public Plan add(Plan plan){Objects.requireNonNull(plan);if(plans.putIfAbsent(plan.id(),plan)!=null)throw new IllegalArgumentException("Duplicate plan id");return plan;}
 public Plan replace(Plan plan){Objects.requireNonNull(plan);if(!plans.containsKey(plan.id()))throw new IllegalArgumentException("Unknown plan: "+plan.id());plans.put(plan.id(),plan);return plan;}
 public void restore(List<Plan> snapshot){
  Objects.requireNonNull(snapshot);Map<PlanId,Plan> restored=new LinkedHashMap<>();
  for(Plan p:snapshot)if(restored.putIfAbsent(p.id(),Objects.requireNonNull(p))!=null)throw new IllegalArgumentException("Duplicate plan id: "+p.id());
  plans.clear();plans.putAll(restored);
 }
}