package foreverlive.modid.domain.agent;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class WorkGoalScorerTest {
 @Test void workMotivationIsPersonalAndBounded() {
  WorkMotivation motivation = new WorkMotivation(80.0f, 50.0f);
  assertEquals(40.0f, motivation.score(100.0f));
  assertEquals(20.0f, motivation.score(50.0f));
  assertEquals(0.0f, motivation.score(0.0f));
  assertEquals(0.0f, new WorkMotivation(-1.0f, 50.0f).score(100.0f));
  assertEquals(100.0f, new WorkMotivation(150.0f, 150.0f).score(100.0f));
 }
 @Test void noOpportunityMeansNoWorkGoalMotivation() {
  AgentState agent = new AgentState(ActorId.random());
  agent.setWorkMotivation(new WorkMotivation(100.0f, 100.0f));
  WorkGoalScorer scorer = new WorkGoalScorer();
  assertEquals(0.0f, scorer.score(agent, new GoalScoringContext(6000L, false)));
  assertTrue(scorer.score(agent, new GoalScoringContext(6000L, false, 75.0f)) > 0.0f);
 }
 @Test void eachAgentOwnsItsEconomicDisposition() {
  AgentState first = new AgentState(ActorId.random());
  AgentState second = new AgentState(ActorId.random());
  first.setWorkMotivation(new WorkMotivation(90.0f, 80.0f));
  assertNotEquals(first.workMotivation(), second.workMotivation());
  assertEquals(new WorkMotivation(90.0f, 80.0f), first.workMotivation());
 }
}
