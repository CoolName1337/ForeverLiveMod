package foreverlive.modid.domain.employment;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
class EmploymentContractTest {
 private static final ActorId EMPLOYER = ActorId.random();
 private static final ActorId WORKER = ActorId.random();
 private static final ResourceBundle WAGE = ResourceBundle.of(Map.of(new ResourceId("minecraft:emerald"), 3L));
 private WorkOffer offer(Optional<ActorId> candidate, long expiry) {
  return new WorkOffer(WorkOfferId.random(), EMPLOYER, candidate,
   new WorkActivityId("forever_live:woodcutting"), WAGE, 100L, expiry);
 }
 @Test void eligibleAgentCanAcceptAndContractCanBeCompleted() {
  WorkOffer offer = offer(Optional.of(WORKER), 200L);
  EmploymentContract contract = EmploymentContract.fromAcceptedOffer(offer, WORKER, 120L);
  assertEquals(EmploymentContract.Status.ACTIVE, contract.status());
  assertEquals(EMPLOYER, contract.employer()); assertEquals(WORKER, contract.employee());
  assertEquals(WAGE, contract.compensation());
  EmploymentContract completed = contract.complete(180L);
  assertEquals(EmploymentContract.Status.COMPLETED, completed.status());
  assertEquals(180L, completed.closedAt());
  assertEquals(EmploymentContract.Status.ACTIVE, contract.status());
 }
 @Test void expiredOrAddressedToAnotherAgentOfferCannotBeAccepted() {
  WorkOffer offer = offer(Optional.of(WORKER), 150L);
  assertThrows(IllegalStateException.class, () -> EmploymentContract.fromAcceptedOffer(offer, WORKER, 150L));
  assertThrows(IllegalStateException.class, () -> EmploymentContract.fromAcceptedOffer(offer, ActorId.random(), 120L));
 }
 @Test void publicOfferCanBeAcceptedButEmployerCannotAcceptOwnOffer() {
  WorkOffer offer = offer(Optional.empty(), 200L);
  assertTrue(offer.canBeAcceptedBy(WORKER, 120L)); assertFalse(offer.canBeAcceptedBy(EMPLOYER, 120L));
 }
 @Test void closedContractCannotBeClosedAgain() {
  EmploymentContract contract = EmploymentContract.fromAcceptedOffer(offer(Optional.of(WORKER), 200L), WORKER, 120L).terminate(130L);
  assertThrows(IllegalStateException.class, () -> contract.complete(140L));
 }
}
