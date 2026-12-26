package foreverlive.modid.domain.planning;
import foreverlive.modid.domain.shared.ActorId;
import java.util.*;
/** Revisable strategy for an objective; the agent still chooses whether to act. */
public record Plan(PlanId id,ActorId ownerId,ObjectiveId objectiveId,String rationale,PlanStatus status,
 List<PlanStep> steps,long createdAt,long updatedAt){
 public Plan{
  Objects.requireNonNull(id);Objects.requireNonNull(ownerId);Objects.requireNonNull(objectiveId);
  rationale=Objects.requireNonNullElse(rationale,"").trim();Objects.requireNonNull(status);
  steps=List.copyOf(Objects.requireNonNull(steps));createdAt=Math.max(0L,createdAt);updatedAt=Math.max(createdAt,updatedAt);
  if(steps.size()>128)throw new IllegalArgumentException("A plan cannot contain more than 128 steps");
  validateSteps(steps);
 }
 public static Plan draft(ActorId owner,ObjectiveId objective,String rationale,List<PlanStep> steps,long now){
  return new Plan(PlanId.create(),owner,objective,rationale,PlanStatus.DRAFT,steps,now,now);
 }
 public List<PlanStep> readySteps(){
  Set<String> completed=new HashSet<>();
  for(PlanStep step:steps)if(step.status()==PlanStepStatus.COMPLETED||step.status()==PlanStepStatus.SKIPPED)completed.add(step.id());
  return steps.stream().filter(s->s.status()==PlanStepStatus.PENDING).filter(s->completed.containsAll(s.dependsOn())).toList();
 }
 public Plan withStatus(PlanStatus next,long now){
  if(status.isTerminal())throw new IllegalStateException("Terminal plan cannot transition");
  return new Plan(id,ownerId,objectiveId,rationale,Objects.requireNonNull(next),steps,createdAt,now);
 }
 public Plan updateStep(String stepId,PlanStepStatus next,long now){
  if(status.isTerminal())throw new IllegalStateException("Terminal plan cannot change");
  Objects.requireNonNull(next);List<PlanStep> updated=new ArrayList<>(steps.size());boolean found=false;
  for(PlanStep step:steps){
   if(step.id().equals(stepId)){
    if(next==PlanStepStatus.IN_PROGRESS&&!readySteps().contains(step))throw new IllegalStateException("Step dependencies are not completed");
    updated.add(step.withStatus(next));found=true;
   }else updated.add(step);
  }
  if(!found)throw new IllegalArgumentException("Unknown plan step: "+stepId);
  return new Plan(id,ownerId,objectiveId,rationale,status,updated,createdAt,now);
 }
 private static void validateSteps(List<PlanStep> steps){
  Map<String,PlanStep> byId=new LinkedHashMap<>();
  for(PlanStep step:steps)if(byId.putIfAbsent(step.id(),step)!=null)throw new IllegalArgumentException("Duplicate plan step: "+step.id());
  for(PlanStep step:steps)for(String dep:step.dependsOn())if(!byId.containsKey(dep))throw new IllegalArgumentException("Unknown dependency "+dep+" for "+step.id());
  Set<String> visiting=new HashSet<>(),visited=new HashSet<>();for(PlanStep step:steps)visit(step.id(),byId,visiting,visited);
 }
 private static void visit(String id,Map<String,PlanStep> steps,Set<String> visiting,Set<String> visited){
  if(visited.contains(id))return;if(!visiting.add(id))throw new IllegalArgumentException("Cyclic plan dependencies");
  for(String dep:steps.get(id).dependsOn())visit(dep,steps,visiting,visited);visiting.remove(id);visited.add(id);
 }
}