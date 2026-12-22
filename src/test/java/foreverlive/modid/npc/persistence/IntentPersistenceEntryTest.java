package foreverlive.modid.npc.persistence;
import foreverlive.modid.domain.intent.Intent;
import foreverlive.modid.domain.intent.IntentStatus;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IntentPersistenceEntryTest {
 @Test void persistenceValueRoundTripsEveryFieldAndLifecycleState() {
  ActorId owner=ActorId.random();
  Intent source=Intent.create(owner,"need:need_hunger","satisfy:need_hunger","Hunger is urgent",84.5f,120,24_120).withStatus(IntentStatus.SUSPENDED,180);
  assertEquals(source,IntentPersistenceEntry.from(source).toDomain());
 }
 @Test void invalidPersistedEntryCanBeRejectedIndependently() {
  IntentPersistenceEntry invalid=new IntentPersistenceEntry("bad-id","bad-owner","kind","outcome","",10,1,0,"ACTIVE",1);
  assertThrows(IllegalArgumentException.class,invalid::toDomain);
 }
}