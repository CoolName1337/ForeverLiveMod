package foreverlive.modid.domain.planning;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.intent.Intent;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
class AgentPlanningAggregateTest{
 @Test void objectiveCanReferenceOnlyAnIntentOwnedByTheAgent(){
  ActorId owner=ActorId.random();AgentState agent=new AgentState(owner);
  Intent intent=agent.intents().raise(Intent.create(owner,"need:hunger","satisfy:hunger","Hungry",70,1,100));
  Objective objective=Objective.create(owner,null,intent.id(),"Secure food","food:8","",PlanningHorizon.SHORT_TERM,70,2,100);
  assertEquals(objective,agent.raiseObjective(objective));
  assertThrows(IllegalArgumentException.class,()->agent.raiseObjective(Objective.create(owner,null,
   foreverlive.modid.domain.intent.IntentId.create(),"Unknown source","x","",PlanningHorizon.SHORT_TERM,10,3,100)));
 }
 @Test void planMustBelongToAgentAndReferenceAnOpenObjective(){
  ActorId owner=ActorId.random();AgentState agent=new AgentState(owner);
  Objective objective=agent.raiseObjective(Objective.create(owner,null,"Expand farm","farm:larger","",PlanningHorizon.LONG_TERM,60,1,100));
  Plan plan=Plan.draft(owner,objective.id(),"Survey then prepare land",List.of(
   PlanStep.pending("survey","Survey land","",Set.of())),2);
  assertEquals(plan,agent.addPlan(plan));
  assertThrows(IllegalArgumentException.class,()->agent.addPlan(Plan.draft(ActorId.random(),
   objective.id(),"Foreign plan",List.of(),3)));
  agent.objectives().transition(objective.id(),ObjectiveStatus.COMPLETED,4);
  assertThrows(IllegalStateException.class,()->agent.addPlan(Plan.draft(owner,
   objective.id(),"Late plan",List.of(),5)));
 }
}