package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.npc.SyncCategory;
import foreverlive.modid.domain.agent.GoalId;
import foreverlive.modid.domain.agent.DecisionTrace;
import foreverlive.modid.domain.agent.GoalIntent;
import foreverlive.modid.domain.agent.GoalSelectionPolicy;
import foreverlive.modid.domain.agent.AgentDecisionEngine;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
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
    private DecisionTrace lastDecisionTrace;
    private long hungerRetryAfterTick;

    /** Latest completed server-side arbitration; null until the first decision pass. */
    public DecisionTrace getLastDecisionTrace() {
        return lastDecisionTrace;
    }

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
        var relationships = foreverlive.modid.npc.social.RelationshipGraphSavedData
                .get(((net.minecraft.server.level.ServerLevel) npc.level()).getServer()).graph();
        var evaluation = decisionEngine.evaluate(
                npc.agentState(),
                worldTime % 24_000L,
                recentlyHurt,
                relationships
        );

        NeedType winner = resolveGoal(evaluation.bestGoalId());
        GoalId incumbentGoal = goalIdFor(currentActiveGoal == null ? NeedType.IDLE : currentActiveGoal);
        if (winner == NeedType.HUNGER && currentActiveGoal != NeedType.HUNGER && worldTime < hungerRetryAfterTick) {
            lastDecisionTrace = new DecisionTrace(worldTime, incumbentGoal, evaluation.bestGoalId(), incumbentGoal,
                    evaluation.bestScore(), evaluation.currentGoalScore(), DecisionTrace.Outcome.HELD_BY_HYSTERESIS,
                    evaluation.candidates(), "Food acquisition is temporarily backed off after no known source was available");
            return;
        }
        if (winner == currentActiveGoal) {
            lastGoalScore = evaluation.currentGoalScore();
            lastDecisionTrace = new DecisionTrace(
                    worldTime,
                    incumbentGoal,
                    evaluation.bestGoalId(),
                    goalIdFor(currentActiveGoal == null ? NeedType.IDLE : currentActiveGoal),
                    evaluation.bestScore(),
                    evaluation.currentGoalScore(),
                    DecisionTrace.Outcome.ALREADY_ACTIVE,
                    evaluation.candidates(),
                    "The highest-scoring goal is already active; no behavior transition was needed"
            );
            return;
        }

        lastGoalScore = evaluation.currentGoalScore();
        boolean isFree = currentActiveGoal == null || currentActiveGoal == NeedType.IDLE;
        if (GoalSelectionPolicy.shouldReplace(evaluation.bestScore(), lastGoalScore, isFree)) {
            startBehavior(winner, evaluation.bestScore());
            GoalId activeAfter = goalIdFor(currentActiveGoal == null ? NeedType.IDLE : currentActiveGoal);
            lastDecisionTrace = new DecisionTrace(
                    worldTime,
                    incumbentGoal,
                    evaluation.bestGoalId(),
                    activeAfter,
                    evaluation.bestScore(),
                    evaluation.currentGoalScore(),
                    DecisionTrace.Outcome.APPLIED,
                    evaluation.candidates(),
                    activeAfter.equals(evaluation.bestGoalId())
                            ? "The preferred goal passed the replacement policy and its behavior was started"
                            : "The preferred goal passed arbitration, but no matching behavior was available; the adapter fell back to idle"
            );
        } else {
            lastDecisionTrace = new DecisionTrace(
                    worldTime,
                    incumbentGoal,
                    evaluation.bestGoalId(),
                    incumbentGoal,
                    evaluation.bestScore(),
                    evaluation.currentGoalScore(),
                    DecisionTrace.Outcome.HELD_BY_HYSTERESIS,
                    evaluation.candidates(),
                    "The preferred goal did not exceed the incumbent score by the required hysteresis margin; the current behavior was retained"
            );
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
        long now = npc.level().getGameTime();
        npc.stopActiveAction(now, "A more important goal replaced the current action");
        Behavior previous = activeBehavior;
        activeBehavior = null;
        if (previous != null) previous.onStop(npc);

        // SOCIAL is a real goal with a bounded social encounter adapter.
        if (type == NeedType.SOCIAL) {
            AgentAction action = new AgentAction(npc.actorId(), ActionType.SOCIALIZE, null);
            if (npc.startAction(action, now, "Find a nearby non-hostile NPC and socialize")) {
                currentActiveGoal = NeedType.SOCIAL;
                lastGoalScore = score;
                npc.agentState().setActiveGoal(new GoalIntent(GoalId.SOCIALIZE, score, now));
                npc.syncTracker.markDirty(SyncCategory.GOAL);
                return;
            }
            // Short backoff when nobody suitable is nearby; do not spin on an impossible goal.
            npc.setNeedValue(NeedType.SOCIAL, 95.0f);
            type = NeedType.IDLE;
        }

        // EXPLORE is a domain goal with a real action adapter, not a legacy behavior.
        if (type == NeedType.EXPLORE) {
            AgentAction action = new AgentAction(npc.actorId(), ActionType.EXPLORE, null);
            if (npc.startAction(action, now, "Explore the surrounding area")) {
                currentActiveGoal = NeedType.EXPLORE;
                lastGoalScore = score;
                npc.agentState().setActiveGoal(new GoalIntent(
                        GoalId.EXPLORE, score, now));
                npc.syncTracker.markDirty(SyncCategory.GOAL);
                return;
            }
            type = NeedType.IDLE;
        }

        if (type == NeedType.HUNGER && startEatingAction(now, score)) {
            lastGoalScore = score;
            return;
        }

        // First try a remembered dropped consumable. If none is known, hunger-specific
        // world actions below try natural and stored food sources.
        ActionType collectionType = switch (type) {
            case HUNGER -> ActionType.COLLECT_FOOD;
            case THIRST -> ActionType.COLLECT_DRINK;
            default -> null;
        };
        if (collectionType != null) {
            AgentAction collection = new AgentAction(npc.actorId(), collectionType, null);
            String reason = type == NeedType.HUNGER
                    ? "Acquire nearby food to satisfy hunger"
                    : "Acquire nearby drinking supplies to satisfy thirst";
            if (npc.startAction(collection, now, reason)) {
                currentActiveGoal = type;
                lastGoalScore = score;
                npc.agentState().setActiveGoal(new GoalIntent(goalIdFor(type), score, now));
                npc.syncTracker.markDirty(SyncCategory.GOAL);
                return;
            }
        }

        // Natural food acquisition uses remembered world knowledge. The action adapter
        // revalidates the live block state before harvesting a remembered source.
        if (type == NeedType.HUNGER) {
            AgentAction berries = new AgentAction(npc.actorId(), ActionType.GATHER_BERRIES, null);
            if (npc.startAction(berries, now, "Gather food from a known ripe sweet-berry bush")) {
                currentActiveGoal = NeedType.HUNGER;
                lastGoalScore = score;
                npc.agentState().setActiveGoal(new GoalIntent(GoalId.EAT, score, now));
                npc.syncTracker.markDirty(SyncCategory.GOAL);
                return;
            }
        }

        if (type == NeedType.HUNGER) {
            AgentAction containerFood = new AgentAction(npc.actorId(), ActionType.TAKE_FOOD_FROM_CONTAINER, null);
            if (npc.startAction(containerFood, now, "Inspect a remembered container for food and take available stock")) {
                currentActiveGoal = NeedType.HUNGER;
                lastGoalScore = score;
                npc.agentState().setActiveGoal(new GoalIntent(GoalId.EAT, score, now));
                npc.syncTracker.markDirty(SyncCategory.GOAL);
                return;
            }

            // No known source is currently actionable. Search with Minecraft navigation;
            // world sensors keep updating knowledge while the agent moves.
            AgentAction search = new AgentAction(npc.actorId(), ActionType.SEARCH_FOR_FOOD, null);
            if (npc.startAction(search, now, "Search nearby for food sources and update world knowledge")) {
                currentActiveGoal = NeedType.HUNGER;
                lastGoalScore = score;
                npc.agentState().setActiveGoal(new GoalIntent(GoalId.EAT, score, now));
                npc.syncTracker.markDirty(SyncCategory.GOAL);
                return;
            }
        }

        Behavior next = BehaviorRegistry.create(type);
        if (next == null && type != NeedType.IDLE) {
            type = NeedType.IDLE;
            next = BehaviorRegistry.create(type);
        }

        currentActiveGoal = type;
        lastGoalScore = score;
        npc.agentState().setActiveGoal(new GoalIntent(
                goalIdFor(type), score, npc.level().getGameTime()));
        activeBehavior = next;

        if (next != null) next.onStart(npc);
        npc.syncTracker.markDirty(SyncCategory.GOAL);
    }

    private boolean startEatingAction(long now, float score) {
        if (npc.getNeedValue(NeedType.HUNGER) > 90.0f) return false;
        AgentAction eating = new AgentAction(npc.actorId(), ActionType.EAT_FOOD, null);
        if (!npc.startAction(eating, now, "Eat food carried in personal inventory")) return false;
        currentActiveGoal = NeedType.HUNGER;
        lastGoalScore = score;
        npc.agentState().setActiveGoal(new GoalIntent(GoalId.EAT, score, now));
        npc.syncTracker.markDirty(SyncCategory.GOAL);
        return true;
    }

    private void updateActiveBehavior() {
        if (npc.hasRunningAction()) return;

        if (activeBehavior == null) {
            if (currentActiveGoal == NeedType.HUNGER && startEatingAction(npc.level().getGameTime(), lastGoalScore)) return;
            activeBehavior = BehaviorRegistry.create(currentActiveGoal);
            if (activeBehavior != null) activeBehavior.onStart(npc);
        }

        Behavior behavior = activeBehavior;
        if (behavior == null) {
            currentActiveGoal = NeedType.IDLE;
            npc.agentState().setActiveGoal(new GoalIntent(GoalId.IDLE, 0.0f, npc.level().getGameTime()));
            npc.syncTracker.markDirty(SyncCategory.GOAL);
            return;
        }

        behavior.onUpdate(npc);
        if (behavior != activeBehavior) return;

        if (behavior.isFinished(npc) && currentActiveGoal != NeedType.IDLE) {
            if (currentActiveGoal == NeedType.HUNGER) hungerRetryAfterTick = npc.level().getGameTime() + 100L;
            startBehavior(NeedType.IDLE, 5.0f);
        }
    }

    public void stopActiveBehavior() {
        npc.stopActiveAction(npc.level().getGameTime(), "The active goal was explicitly stopped");
        Behavior previous = activeBehavior;
        activeBehavior = null;
        currentActiveGoal = NeedType.IDLE;
        npc.agentState().setActiveGoal(new GoalIntent(GoalId.IDLE, 0.0f, npc.level().getGameTime()));
        if (previous != null) previous.onStop(npc);
    }
}
