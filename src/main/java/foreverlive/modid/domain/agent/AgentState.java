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
    private final Map<NeedId, NeedState> needs = new LinkedHashMap<>();
    private final Map<NeedId, NeedState> readOnlyNeeds = Collections.unmodifiableMap(needs);
    private final AgentPersonality personality = new AgentPersonality();
    private final SocialMemory socialMemory = new SocialMemory();
    private final AgentMemory memory = new AgentMemory();
    private GoalIntent activeGoal;
    private WorkMotivation workMotivation = new WorkMotivation(50.0f, 50.0f);
    private PerceptionSnapshot perception = PerceptionSnapshot.empty();

    public AgentState(ActorId id) { this.id = Objects.requireNonNull(id, "id"); }
    public ActorId id() { return id; }
    public AgentPersonality personality() { return personality; }
    public SocialMemory socialMemory() { return socialMemory; }
    public AgentMemory memory() { return memory; }
    public GoalIntent activeGoal() { return activeGoal; }
    public WorkMotivation workMotivation() { return workMotivation; }
    public void setWorkMotivation(WorkMotivation motivation) {
        workMotivation = Objects.requireNonNull(motivation, "motivation");
    }
    public void setActiveGoal(GoalIntent goal) { activeGoal = goal; }
    public PerceptionSnapshot perception() { return perception; }

    public void updatePerception(PerceptionSnapshot snapshot) {
        perception = Objects.requireNonNull(snapshot, "snapshot");
    }

    public void restoreIdentity(ActorId restoredId) {
        id = Objects.requireNonNull(restoredId, "restoredId");
    }

    public NeedState getNeed(NeedId id) {
        return needs.get(Objects.requireNonNull(id, "id"));
    }

    public void configureNeed(NeedId id, NeedState state) {
        needs.put(Objects.requireNonNull(id, "id"), Objects.requireNonNull(state, "state"));
    }

    public NeedState configureNeedIfAbsent(NeedId id, Supplier<NeedState> factory) {
        return needs.computeIfAbsent(Objects.requireNonNull(id, "id"),
                ignored -> Objects.requireNonNull(factory.get(), "factory result"));
    }

    /** Advance all needs using domain time; the caller converts its clock into these units. */
    public void advanceNeeds(float elapsedUnits) {
        if (!Float.isFinite(elapsedUnits) || elapsedUnits <= 0.0f) return;
        for (NeedState need : needs.values()) need.advance(elapsedUnits);
    }

    /** Read-only live view; the aggregate remains the sole owner of its need collection. */
    public Map<NeedId, NeedState> needs() { return readOnlyNeeds; }
}
