package foreverlive.modid.npc.persistence;
import foreverlive.modid.domain.planning.*;
import foreverlive.modid.domain.intent.IntentId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
class PlanningPersistenceEntryTest{
 @Test void objectiveRoundTripsAllFieldsIncludingSourceIntentAndParent(){
  ActorId owner=ActorId.random();
  Objective parent=Objective.create(owner,null,"Grow food","food:more","",PlanningHorizon.STRATEGIC,90,10,500);
  Objective source=Objective.create(owner,parent.id(),IntentId.create(),"Expand wheat production","wheat-output:increase",
   "Forecast indicates future demand",PlanningHorizon.STRATEGIC,87.5f,100,500).withStatus(ObjectiveStatus.SUSPENDED,200);
  assertEquals(source,ObjectivePersistenceEntry.from(source).toDomain());
 }
 @Test void planRoundTripsStepsDependenciesAndStatuses(){
  Plan p=Plan.draft(ActorId.random(),ObjectiveId.create(),"Establish new field",List.of(
   PlanStep.pending("survey","Survey land","",Set.of()),PlanStep.pending("clear","Clear land","",Set.of("survey")),
   PlanStep.pending("plant","Plant wheat","",Set.of("clear"))),100).withStatus(PlanStatus.ACTIVE,120)
   .updateStep("survey",PlanStepStatus.COMPLETED,150);
  assertEquals(p,PlanPersistenceEntry.from(p).toDomain());
 }
}