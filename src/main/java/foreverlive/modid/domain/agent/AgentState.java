package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.SocialMemory;
import foreverlive.modid.domain.memory.AgentMemory;
import foreverlive.modid.domain.perception.PerceptionSnapshot;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
/** Persistent domain aggregate for an agent; Minecraft runtime objects are intentionally absent. */
public final class AgentState {
 private ActorId id;
 private final Map<String,NeedState> needs=new LinkedHashMap<>();
 private final AgentPersonality personality = new AgentPersonality();
 private final SocialMemory socialMemory = new SocialMemory();
 private final AgentMemory memory = new AgentMemory();
 private GoalIntent activeGoal;
 private PerceptionSnapshot perception = PerceptionSnapshot.empty();
 public AgentState(ActorId id){this.id=Objects.requireNonNull(id,"id");}
 public ActorId id(){return id;}
 public AgentPersonality personality(){return personality;}
 public SocialMemory socialMemory(){return socialMemory;}
 public AgentMemory memory(){return memory;}
 public GoalIntent activeGoal(){return activeGoal;}
 public void setActiveGoal(GoalIntent goal){activeGoal=goal;}
 public PerceptionSnapshot perception(){return perception;}
 public void updatePerception(PerceptionSnapshot snapshot){perception=Objects.requireNonNull(snapshot,"snapshot");}
 /** Persistence adapter hook for restoring an existing aggregate. */
 public void restoreIdentity(ActorId restoredId){id=Objects.requireNonNull(restoredId,"restoredId");}
 public NeedState getNeed(String key){return needs.get(Objects.requireNonNull(key,"key"));}
 public void configureNeed(String key,NeedState state){needs.put(Objects.requireNonNull(key,"key"),Objects.requireNonNull(state,"state"));}
 public NeedState configureNeedIfAbsent(String key,Supplier<NeedState> factory){
  return needs.computeIfAbsent(Objects.requireNonNull(key,"key"),ignored->Objects.requireNonNull(factory.get(),"factory result"));
 }
 public Map<String,NeedState> needs(){return Collections.unmodifiableMap(needs);}
}
