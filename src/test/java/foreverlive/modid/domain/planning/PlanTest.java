package foreverlive.modid.domain.planning;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
class PlanTest{
 @Test void onlyStepsWithCompletedDependenciesAreReady(){
  Plan p=Plan.draft(ActorId.random(),ObjectiveId.create(),"Prepare wheat field",List.of(
   PlanStep.pending("survey","Identify suitable land","",Set.of()),
   PlanStep.pending("clear","Prepare the field","",Set.of("survey")),
   PlanStep.pending("plant","Plant wheat","",Set.of("clear"))),10);
  assertEquals(List.of("survey"),p.readySteps().stream().map(PlanStep::id).toList());
  p=p.updateStep("survey",PlanStepStatus.COMPLETED,20);
  assertEquals(List.of("clear"),p.readySteps().stream().map(PlanStep::id).toList());
 }
 @Test void rejectsMissingAndCyclicDependencies(){
  assertThrows(IllegalArgumentException.class,()->new Plan(PlanId.create(),ActorId.random(),ObjectiveId.create(),"",PlanStatus.DRAFT,
   List.of(PlanStep.pending("a","A","",Set.of("missing"))),0,0));
  assertThrows(IllegalArgumentException.class,()->new Plan(PlanId.create(),ActorId.random(),ObjectiveId.create(),"",PlanStatus.DRAFT,
   List.of(PlanStep.pending("a","A","",Set.of("b")),PlanStep.pending("b","B","",Set.of("a"))),0,0));
 }
 @Test void cannotStartStepBeforeDependenciesAreComplete(){
  Plan p=Plan.draft(ActorId.random(),ObjectiveId.create(),"",List.of(
   PlanStep.pending("a","A","",Set.of()),PlanStep.pending("b","B","",Set.of("a"))),0);
  assertThrows(IllegalStateException.class,()->p.updateStep("b",PlanStepStatus.IN_PROGRESS,1));
 }
}