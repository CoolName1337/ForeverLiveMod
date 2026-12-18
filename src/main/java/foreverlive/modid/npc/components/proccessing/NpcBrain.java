package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.npc.SyncCategory;
import foreverlive.modid.domain.agent.GoalIntent;
import foreverlive.modid.domain.agent.GoalSelectionPolicy;
import foreverlive.modid.domain.agent.AgentDecisionEngine;
import foreverlive.modid.npc.BrainController;
import foreverlive.modid.npc.data.behaviors.Behavior;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.logic.BehaviorRegistry;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;


public class NpcBrain {
    private final AgentDecisionEngine decisionEngine = new AgentDecisionEngine();
    private final NpcEntity npc;
    private NeedType currentActiveGoal;
    private Behavior activeBehavior;
    private float lastGoalScore = 0f;

    public void setCurrentGoal(NeedType goal) {
        this.currentActiveGoal = goal;
        if (goal == null) npc.agentState().setActiveGoal(null);
        else npc.agentState().setActiveGoal(new GoalIntent(goal.getKey(), lastGoalScore, npc.level().getGameTime()));
    }

    public NeedType getCurrentGoal() {
        return this.currentActiveGoal;
    }

    public NpcBrain(NpcEntity npc) {
        this.npc = npc;
        this.currentActiveGoal = NeedType.IDLE;
        this.npc.agentState().setActiveGoal(new GoalIntent(NeedType.IDLE.getKey(), 5.0f, npc.level().getGameTime()));
    }

    public void save(ValueOutput out) {
        if (currentActiveGoal != null) {
            out.putString("current_goal", currentActiveGoal.name());
        }
        out.putFloat("last_goal_score", lastGoalScore);
    }

    public void load(ValueInput in) {
        if (in.contains("current_goal")) {
            try {
                this.currentActiveGoal = NeedType.valueOf(in.getStringOr("current_goal", "IDLE"));
            } catch (IllegalArgumentException e) {
                this.currentActiveGoal = NeedType.IDLE;
            }
        }
        this.lastGoalScore = in.getFloatOr("last_goal_score", 0);
        if (currentActiveGoal != null) {
            npc.agentState().setActiveGoal(new GoalIntent(currentActiveGoal.getKey(), lastGoalScore, npc.level().getGameTime()));
        }
    }

    public void tick() {
        // The server owns decisions and behavior side effects. Clients only render synchronized state.
        if (npc.level().isClientSide()) return;

        updateActiveBehavior();

        if (BrainController.isPhase(this.npc, 5)) return;
        think();
    }
    public void reThink(){
        if (npc.level().isClientSide()) return;
        stopActiveBehavior();
        think();
    }
    public void think() {
        if (npc.level().isClientSide()) return;
        long worldTime = npc.level().getGameTime();
        boolean recentlyHurt = npc.getLastHurtByMob() != null && npc.getLastHurtByMob().isAlive();
        var evaluation = decisionEngine.evaluate(
                npc.agentState(),
                worldTime % 24_000L,
                recentlyHurt
        );

        NeedType winner = resolveGoal(evaluation.bestGoalKey());
        if (winner == currentActiveGoal) {
            lastGoalScore = evaluation.currentGoalScore();
            return;
        }

        lastGoalScore = evaluation.currentGoalScore();
        boolean isFree = currentActiveGoal == null || currentActiveGoal == NeedType.IDLE;
        if (GoalSelectionPolicy.shouldReplace(evaluation.bestScore(), lastGoalScore, isFree)) {
            startBehavior(winner, evaluation.bestScore());
        }
    }

    private NeedType resolveGoal(String key) {
        for (NeedType type : NeedType.values()) {
            if (type.getKey().equals(key)) return type;
        }
        return NeedType.IDLE;
    }

    private void startBehavior(NeedType type, float score) {
        // Detach the previous instance before calling user code; callbacks may re-enter the brain.
        Behavior previous = activeBehavior;
        activeBehavior = null;
        if (previous != null) previous.onStop(npc);

        Behavior next = BehaviorRegistry.create(type);
        if (next == null && type != NeedType.IDLE) {
            type = NeedType.IDLE;
            next = BehaviorRegistry.create(type);
        }

        currentActiveGoal = type;
        lastGoalScore = score;
        npc.agentState().setActiveGoal(new GoalIntent(type.getKey(), score, npc.level().getGameTime()));
        activeBehavior = next;

        if (next != null) {
            next.onStart(npc);
        }

        npc.syncTracker.markDirty(SyncCategory.GOAL);
    }

    private void updateActiveBehavior() {
        if (activeBehavior == null) {
            // A loaded goal is restored lazily so its runtime state is always fresh.
            activeBehavior = BehaviorRegistry.create(currentActiveGoal);
            if (activeBehavior != null) activeBehavior.onStart(npc);
        }

        Behavior behavior = activeBehavior;
        if (behavior == null) {
            currentActiveGoal = NeedType.IDLE;
            npc.agentState().setActiveGoal(new GoalIntent(NeedType.IDLE.getKey(), 0.0f, npc.level().getGameTime()));
            return;
        }

        behavior.onUpdate(npc);

        // A behavior may stop or replace itself from inside a callback.
        if (behavior != activeBehavior) return;

        if (behavior.isFinished(npc) && currentActiveGoal != NeedType.IDLE) {
            startBehavior(NeedType.IDLE, 5.0f);
        }
    }

    public void stopActiveBehavior() {
        Behavior previous = activeBehavior;
        activeBehavior = null;
        currentActiveGoal = NeedType.IDLE;
        npc.agentState().setActiveGoal(new GoalIntent(NeedType.IDLE.getKey(), 0.0f, npc.level().getGameTime()));
        if (previous != null) previous.onStop(npc);
    }
}
