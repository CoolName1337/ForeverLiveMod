package foreverlive.modid.domain.planning;
import java.util.Objects;
import java.util.Set;
/** Declarative milestone, not an executable Behavior or Action. */
public record PlanStep(String id,String desiredOutcome,String rationale,Set<String> dependsOn,PlanStepStatus status){
 public PlanStep{
  id=required(id,"id");desiredOutcome=required(desiredOutcome,"desiredOutcome");
  rationale=Objects.requireNonNullElse(rationale,"").trim();dependsOn=Set.copyOf(Objects.requireNonNull(dependsOn));
  if(dependsOn.contains(id))throw new IllegalArgumentException("Plan step cannot depend on itself");
  if(dependsOn.size()>128)throw new IllegalArgumentException("A plan step cannot have more than 128 dependencies");
  Objects.requireNonNull(status);for(String dependency:dependsOn)required(dependency,"dependency");
 }
 public static PlanStep pending(String id,String outcome,String rationale,Set<String> dependencies){
  return new PlanStep(id,outcome,rationale,dependencies,PlanStepStatus.PENDING);
 }
 public PlanStep withStatus(PlanStepStatus next){return new PlanStep(id,desiredOutcome,rationale,dependsOn,Objects.requireNonNull(next));}
 private static String required(String value,String name){Objects.requireNonNull(value,name);String v=value.trim();if(v.isEmpty())throw new IllegalArgumentException(name+" must not be blank");return v;}
}