package foreverlive.modid.domain.agent;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.intent.IntentBoard;
import foreverlive.modid.domain.memory.AgentMemory;
import foreverlive.modid.domain.perception.PerceptionSnapshot;
import foreverlive.modid.domain.planning.ObjectiveBoard;
import foreverlive.modid.domain.planning.PlanBoard;
import foreverlive.modid.domain.planning.Objective;
import foreverlive.modid.domain.planning.Plan;
import java.util.*;
import java.util.function.Supplier;
/** Persistent domain aggregate for an agent; Minecraft runtime objects are intentionally absent. */
public final class AgentState{
 private ActorId id;private final Map<NeedId,NeedState> needs=new LinkedHashMap<>();
 private final Map<NeedId,NeedState> readOnlyNeeds=Collections.unmodifiableMap(needs);
 private final AgentPersonality personality=new AgentPersonality();private final AgentMemory memory=new AgentMemory();
 private final IntentBoard intents=new IntentBoard();private final ObjectiveBoard objectives=new ObjectiveBoard();private final PlanBoard plans=new PlanBoard();
 private GoalIntent activeGoal;private PerceptionSnapshot perception=PerceptionSnapshot.empty();
 public AgentState(ActorId id){this.id=Objects.requireNonNull(id);}
 public ActorId id(){return id;}public AgentPersonality personality(){return personality;}public AgentMemory memory(){return memory;}
 public IntentBoard intents(){return intents;}public ObjectiveBoard objectives(){return objectives;}public PlanBoard plans(){return plans;}
 public GoalIntent activeGoal(){return activeGoal;}public void setActiveGoal(GoalIntent goal){activeGoal=goal;}
 public PerceptionSnapshot perception(){return perception;}
 public void updatePerception(PerceptionSnapshot snapshot){perception=Objects.requireNonNull(snapshot);}
 public void restoreIdentity(ActorId restoredId){id=Objects.requireNonNull(restoredId);}
 public NeedState getNeed(NeedId id){return needs.get(Objects.requireNonNull(id));}
 public void configureNeed(NeedId id,NeedState state){needs.put(Objects.requireNonNull(id),Objects.requireNonNull(state));}
 public NeedState configureNeedIfAbsent(NeedId id,Supplier<NeedState> factory){
  return needs.computeIfAbsent(Objects.requireNonNull(id),ignored->Objects.requireNonNull(factory.get()));
 }
 public void advanceNeeds(float elapsedUnits){
  if(!Float.isFinite(elapsedUnits)||elapsedUnits<=0.0f)return;for(NeedState need:needs.values())need.advance(elapsedUnits);
 }
 public Map<NeedId,NeedState> needs(){return readOnlyNeeds;}
}