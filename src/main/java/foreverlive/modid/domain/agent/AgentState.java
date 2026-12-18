package foreverlive.modid.domain.agent;

import foreverlive.modid.domain.shared.ActorId;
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
 public AgentState(ActorId id){this.id=Objects.requireNonNull(id,"id");}
 public ActorId id(){return id;}
 public AgentPersonality personality(){return personality;}
 /** Persistence adapter hook for restoring an existing aggregate. */
 public void restoreIdentity(ActorId restoredId){id=Objects.requireNonNull(restoredId,"restoredId");}
 public NeedState getNeed(String key){return needs.get(Objects.requireNonNull(key,"key"));}
 public void configureNeed(String key,NeedState state){needs.put(Objects.requireNonNull(key,"key"),Objects.requireNonNull(state,"state"));}
 public NeedState configureNeedIfAbsent(String key,Supplier<NeedState> factory){
  return needs.computeIfAbsent(Objects.requireNonNull(key,"key"),ignored->Objects.requireNonNull(factory.get(),"factory result"));
 }
 public Map<String,NeedState> needs(){return Collections.unmodifiableMap(needs);}
}
