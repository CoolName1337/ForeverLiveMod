package foreverlive.modid.domain.intent;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class IntentBoardTest {
 @Test void raisingSameActiveIntentRefreshesInsteadOfSpammingDuplicates() {
  ActorId owner=ActorId.random(); IntentBoard board=new IntentBoard();
  Intent first=board.raise(Intent.create(owner,"need.food","obtain_food","Hungry",35,10,0));
  Intent refreshed=board.raise(Intent.create(owner,"need.food","obtain_food","Still hungry",70,20,0));
  assertEquals(first.id(),refreshed.id()); assertEquals(1,board.all().size());
  assertEquals(70,refreshed.motivation()); assertEquals("Still hungry",refreshed.reason()); assertEquals(10,refreshed.createdAt());
 }
 @Test void terminalIntentDoesNotBlockANewIntentForSameOutcome() {
  ActorId owner=ActorId.random(); IntentBoard board=new IntentBoard();
  Intent first=board.raise(Intent.create(owner,"need.food","obtain_food","Hungry",50,10,0));
  board.transition(first.id(),IntentStatus.COMPLETED,15);
  Intent second=board.raise(Intent.create(owner,"need.food","obtain_food","Hungry again",60,20,0));
  assertNotEquals(first.id(),second.id()); assertEquals(2,board.all().size()); assertEquals(1,board.active().size());
 }
 @Test void expiryAndTerminalTransitionsAreExplicit() {
  IntentBoard board=new IntentBoard(); Intent intent=board.raise(Intent.create(ActorId.random(),"personal.goal","build_shelter","Needs a home",40,100,200));
  assertTrue(board.expireAt(199).isEmpty()); List<Intent> expired=board.expireAt(200);
  assertEquals(1,expired.size()); assertEquals(IntentStatus.EXPIRED,expired.getFirst().status());
  assertThrows(IllegalStateException.class,()->board.transition(intent.id(),IntentStatus.ACTIVE,201));
 }
 @Test void activeIntentsAreOrderedByMotivation() {
  ActorId owner=ActorId.random(); IntentBoard board=new IntentBoard();
  board.raise(Intent.create(owner,"personal.goal","build_home","",20,1,0));
  board.raise(Intent.create(owner,"need.food","obtain_food","",80,2,0));
  assertEquals("need.food",board.active().getFirst().kind());
  assertThrows(UnsupportedOperationException.class,()->board.active().clear());
 }
 @Test void restoreRejectsDuplicateIds() {
  Intent intent=Intent.create(ActorId.random(),"need.food","obtain_food","",10,1,0); IntentBoard board=new IntentBoard();
  assertThrows(IllegalArgumentException.class,()->board.restore(List.of(intent,intent)));
 }
 @Test void snapshotCanBeRestoredWithoutLosingLifecycleOrMotivation() {
  ActorId owner=ActorId.random(); IntentBoard original=new IntentBoard();
  Intent active=original.raise(Intent.create(owner,"need.food","obtain_food","Hungry",72,10,500));
  original.transition(active.id(),IntentStatus.SUSPENDED,20);
  Intent completed=original.raise(Intent.create(owner,"personal.goal","build_home","Long term",35,12,0));
  original.transition(completed.id(),IntentStatus.COMPLETED,30);
  IntentBoard restored=new IntentBoard();
  restored.restore(original.all());
  assertEquals(original.all(),restored.all());
  assertEquals(IntentStatus.SUSPENDED,restored.find(active.id()).orElseThrow().status());
  assertEquals(72.0f,restored.find(active.id()).orElseThrow().motivation());
 }
 @Test void refreshCanLowerMotivationWhenTheUnderlyingNeedImproves() {
  ActorId owner=ActorId.random(); IntentBoard board=new IntentBoard();
  Intent first=board.raise(Intent.create(owner,"need.food","obtain_food","Very hungry",90,10,0));
  Intent refreshed=board.raise(Intent.create(owner,"need.food","obtain_food","Less hungry",25,20,0));
  assertEquals(first.id(),refreshed.id());
  assertEquals(25.0f,refreshed.motivation());
 }
}
