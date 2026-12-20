package foreverlive.modid.npc.persistence;
import foreverlive.modid.domain.planning.*;
import foreverlive.modid.domain.shared.ActorId;
import java.util.List;
import java.util.Set;
/** Minecraft-independent snapshot of a plan and its dependency graph. */
public record PlanPersistenceEntry(String id,String owner,String objectiveId,String rationale,String status,
 long createdAt,long updatedAt,List<StepEntry> steps){
 public PlanPersistenceEntry{steps=List.copyOf(steps);}
 public static PlanPersistenceEntry from(Plan p){return new PlanPersistenceEntry(p.id().toString(),p.ownerId().toString(),
  p.objectiveId().toString(),p.rationale(),p.status().name(),p.createdAt(),p.updatedAt(),p.steps().stream().map(StepEntry::from).toList());}
 public Plan toDomain(){return new Plan(PlanId.parse(id),ActorId.parse(owner),ObjectiveId.parse(objectiveId),
  rationale,PlanStatus.valueOf(status),steps.stream().map(StepEntry::toDomain).toList(),createdAt,updatedAt);}
 public record StepEntry(String id,String outcome,String rationale,List<String> dependencies,String status){
  public StepEntry{dependencies=List.copyOf(dependencies);}
  static StepEntry from(PlanStep s){return new StepEntry(s.id(),s.desiredOutcome(),s.rationale(),
   s.dependsOn().stream().sorted().toList(),s.status().name());}
  PlanStep toDomain(){return new PlanStep(id,outcome,rationale,Set.copyOf(dependencies),PlanStepStatus.valueOf(status));}
 }
}