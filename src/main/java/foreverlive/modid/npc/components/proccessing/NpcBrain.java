package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.npc.SyncCategory;
import foreverlive.modid.domain.agent.GoalId;
import foreverlive.modid.domain.agent.GoalIntent;
import foreverlive.modid.domain.agent.GoalSelectionPolicy;
import foreverlive.modid.domain.agent.AgentDecisionEngine;
import foreverlive.modid.npc.BrainController;
import foreverlive.modid.npc.data.behaviors.Behavior;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.logic.BehaviorRegistry;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Minecraft-side adapter for agent decisions.
 *
 * <p>The domain engine selects a GoalId. This class alone translates that intent into the
 * legacy Minecraft behavior implementation and owns its runtime lifecycle.</p>
 */
public class NpcBrain {
    private final AgentDecisionEngine decisionEngine = new AgentDecisionEngine();
    private final NpcEntity npc;
    private NeedType currentActiveGoal;
    private Behavior activeBehavior;
    private float lastGoalScore = 0f;

    public void setCurrentGoal(NeedType goal) {
        this.currentActiveGoal = goal;
        if (goal == null) npc.agentState().setActiveGoal(null);
        else npc.agentState().setActiveGoal(new GoalIntent(goalIdFor(goal), lastGoalScore, npc.level().getGameTime()));
    }

    public NeedType getCurrentGoal() {
        return this.currentActiveGoal;
    }

    public NpcBrain(NpcEntity npc) {
        this.npc = npc;
        this.currentActiveGoal = NeedType.IDLE;
        this.npc.agentState().setActiveGoal(new GoalIntent(GoalId.IDLE, 5.0f, npc.level().getGameTime()));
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
            npc.agentState().setActiveGoal(new GoalIntent(
                    goalIdFor(currentActiveGoal), lastGoalScore, npc.level().getGameTime()));
        }
    }

    public void tick() {
        if (npc.level().isClientSide()) return;
        updateActiveBehavior();
        if (BrainController.isPhase(this.npc, 5)) return;
        think();
    }

    public void reThink() {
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

        NeedType winner = resolveGoal(evaluation.bestGoalId());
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

    /** Explicit anti-corruption mapping: needs and goals have separate identities. */
    private static GoalId goalIdFor(NeedType need) {
        return switch (need) {
            case HUNGER -> GoalId.EAT;
            case THIRST -> GoalId.DRINK;
            case SLEEP -> GoalId.SLEEP;
            case POOP -> GoalId.RESTROOM;
            case SAFETY -> GoalId.SAFETY;
            case SOCIAL -> GoalId.SOCIALIZE;
            case EXPLORE -> GoalId.EXPLORE;
            case IDLE -> GoalId.IDLE;
        };
    }

    /** Translate a domain goal into an available Minecraft behavior. */
    private NeedType resolveGoal(GoalId goalId) {
        for (NeedType type : NeedType.values()) {
            if (goalIdFor(type).equals(goalId)) return type;
        }
        return NeedType.IDLE;
    }

    private void startBehavior(NeedType type, float score) {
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
        npc.agentState().setActiveGoal(new GoalIntent(
                GoalId.of(type.getKey()), score, npc.level().getGameTime()));
        activeBehavior = next;

        if (next != null) next.onStart(npc);
        npc.syncTracker.markDirty(SyncCategory.GOAL);
    }

    private void updateActiveBehavior() {
        if (activeBehavior == null) {
            activeBehavior = BehaviorRegistry.create(currentActiveGoal);
            if (activeBehavior != null) activeBehavior.onStart(npc);
        }

        Behavior behavior = activeBehavior;
        if (behavior == null) {
            currentActiveGoal = NeedType.IDLE;
            npc.agentState().setActiveGoal(new GoalIntent(GoalId.IDLE, 0.0f, npc.level().getGameTime()));
            return;
        }

        behavior.onUpdate(npc);
        if (behavior != activeBehavior) return;

        if (behavior.isFinished(npc) && currentActiveGoal != NeedType.IDLE) {
            startBehavior(NeedType.IDLE, 5.0f);
        }
    }

    public void stopActiveBehavior() {
        Behavior previous = activeBehavior;
        activeBehavior = null;
        currentActiveGoal = NeedType.IDLE;
        npc.agentState().setActiveGoal(new GoalIntent(GoalId.IDLE, 0.0f, npc.level().getGameTime()));
        if (previous != null) previous.onStop(npc);
    }
}
