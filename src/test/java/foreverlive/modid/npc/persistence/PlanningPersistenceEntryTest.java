package foreverlive.modid.npc.persistence;
import foreverlive.modid.domain.planning.*;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
class PlanningPersistenceEntryTest{
 @Test void objectiveRoundTripsAllFields(){
  Objective o=Objective.create(ActorId.random(),null,"Expand wheat production","wheat-output:increase",
   "Forecast indicates future demand",PlanningHorizon.STRATEGIC,87.5f,100,500).withStatus(ObjectiveStatus.SUSPENDED,200);
  assertEquals(o,ObjectivePersistenceEntry.from(o).toDomain());
 }
 @Test void planRoundTripsStepsDependenciesAndStatuses(){
  Plan p=Plan.draft(ActorId.random(),ObjectiveId.create(),"Establish new field",List.of(
   PlanStep.pending("survey","Survey land","",Set.of()),PlanStep.pending("clear","Clear land","",Set.of("survey")),
   PlanStep.pending("plant","Plant wheat","",Set.of("clear"))),100).withStatus(PlanStatus.ACTIVE,120)
   .updateStep("survey",PlanStepStatus.COMPLETED,150);
  assertEquals(p,PlanPersistenceEntry.from(p).toDomain());
 }
}