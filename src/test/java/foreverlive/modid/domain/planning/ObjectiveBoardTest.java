package foreverlive.modid.domain.planning;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ObjectiveBoardTest{
 @Test void deduplicatesEquivalentNonTerminalObjectivesAndRefreshesMotivation(){
  ActorId owner=ActorId.random();ObjectiveBoard board=new ObjectiveBoard();
  Objective first=Objective.create(owner,null,"Secure food","food-reserve:8","Reserve is low",PlanningHorizon.SHORT_TERM,40,10,100);
  Objective duplicate=Objective.create(owner,null,"Secure food","food-reserve:8","Need is urgent",PlanningHorizon.SHORT_TERM,80,20,120);
  board.raise(first);Objective raised=board.raise(duplicate);
  assertEquals(1,board.all().size());assertEquals(first.id(),raised.id());assertEquals(80.0f,raised.priority(),0.001f);
  assertEquals("Need is urgent",raised.rationale());
 }
 @Test void terminalObjectiveDoesNotBlockRecurringObjective(){
  ObjectiveBoard board=new ObjectiveBoard();ActorId owner=ActorId.random();
  Objective first=board.raise(Objective.create(owner,null,"Grow food","food:enough","",PlanningHorizon.MEDIUM_TERM,50,1,100));
  board.transition(first.id(),ObjectiveStatus.COMPLETED,20);
  Objective next=board.raise(Objective.create(owner,null,"Grow food","food:enough","New season",PlanningHorizon.MEDIUM_TERM,60,30,130));
  assertNotEquals(first.id(),next.id());assertEquals(2,board.all().size());
 }
 @Test void childObjectiveMustBelongToAnExistingNonTerminalParent(){
  ActorId owner=ActorId.random();ObjectiveBoard board=new ObjectiveBoard();
  Objective parent=board.raise(Objective.create(owner,null,"Expand farm","farm:larger","",PlanningHorizon.LONG_TERM,70,0,100));
  Objective child=Objective.create(owner,parent.id(),"Find land","land:available","",PlanningHorizon.SHORT_TERM,50,1,50);
  board.raise(child);assertEquals(1,board.childrenOf(parent.id()).size());
  assertThrows(IllegalArgumentException.class,()->board.raise(Objective.create(owner,ObjectiveId.create(),
   "Invalid child","invalid","",PlanningHorizon.SHORT_TERM,10,2,20)));
 }
 @Test void reviewDueIsExplicitAndDoesNotMutateObjective(){
  Objective o=Objective.create(ActorId.random(),null,"Expand farm","farm-area:larger","",PlanningHorizon.LONG_TERM,70,5,50);
  assertFalse(o.isReviewDue(49));assertTrue(o.isReviewDue(50));assertEquals(ObjectiveStatus.ACTIVE,o.status());
 }
}