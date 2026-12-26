package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.npc.SyncCategory;
import foreverlive.modid.npc.AgentPlanningCoordinator;
import foreverlive.modid.domain.agent.GoalId;
import foreverlive.modid.domain.agent.DecisionTrace;
import foreverlive.modid.domain.agent.GoalIntent;
import foreverlive.modid.domain.agent.GoalSelectionPolicy;
import foreverlive.modid.npc.social.RelationshipGraphSavedData;
import net.minecraft.server.level.ServerLevel;
import foreverlive.modid.domain.agent.AgentDecisionEngine;
import foreverlive.modid.domain.observability.SimulationEventType;
import foreverlive.modid.npc.observability.ServerSimulationObservability;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.npc.BrainController;
import foreverlive.modid.entities.NpcEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Minecraft-side adapter for agent decisions.
 *
 * <p>The domain engine selects a GoalId. This class translates that intent into an AgentAction;
 * all execution, cancellation, completion, and failure handling belongs to AgentActionRuntime.</p>
 */
public class NpcBrain {
    private final AgentDecisionEngine decisionEngine = new AgentDecisionEngine();
    private final NpcEntity npc;
    private NeedType currentActiveGoal;
    private float lastGoalScore = 0f;
    private DecisionTrace lastDecisionTrace;
    private long hungerRetryAfterTick;
    private long thirstRetryAfterTick;
    private long restroomRetryAfterTick;
    private final AgentWorkCoordinator workCoordinator;
    private final AgentPlanningCoordinator planningCoordinator;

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
        this.planningCoordinator = new AgentPlanningCoordinator(npc);
        this.workCoordinator = new AgentWorkCoordinator(npc, this);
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
        planningCoordinator.tick();
        workCoordinator.settleFinishedWork(npc.level().getGameTime());
        if (workCoordinator.hasActiveAssignment()) return;
        updateActiveAction();
        if (BrainController.isPhase(this.npc, 5)) return;
        think();
    }

    public void reThink() {
        if (npc.level().isClientSide()) return;
        stopCurrentGoal();
        think();
    }

    public void think() {
        if (npc.level().isClientSide() || workCoordinator.hasActiveAssignment()) return;
        long worldTime = npc.level().getGameTime();
        planningCoordinator.synchronizeIntentPlans();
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
        if (winner == NeedType.HUNGER && currentActiveGoal != NeedType.HUNGER
                && worldTime < hungerRetryAfterTick && !hasKnownFoodSource()) {
            lastDecisionTrace = new DecisionTrace(worldTime, incumbentGoal, evaluation.bestGoalId(), incumbentGoal,
                    evaluation.bestScore(), evaluation.currentGoalScore(), DecisionTrace.Outcome.HELD_BY_HYSTERESIS,
                    evaluation.candidates(), "Food acquisition is temporarily backed off after no known source was available");
            return;
        }
        if (winner == NeedType.THIRST && currentActiveGoal != NeedType.THIRST
                && worldTime < thirstRetryAfterTick && !hasKnownDrinkSource()) {
            lastDecisionTrace = new DecisionTrace(worldTime, incumbentGoal, evaluation.bestGoalId(), incumbentGoal,
                    evaluation.bestScore(), evaluation.currentGoalScore(), DecisionTrace.Outcome.HELD_BY_HYSTERESIS,
                    evaluation.candidates(), "Drink acquisition is temporarily backed off after no known source was available");
            return;
        }
        if (winner == NeedType.POOP && currentActiveGoal != NeedType.POOP
                && worldTime < restroomRetryAfterTick) {
            lastDecisionTrace = new DecisionTrace(worldTime, incumbentGoal, evaluation.bestGoalId(), incumbentGoal,
                    evaluation.bestScore(), evaluation.currentGoalScore(), DecisionTrace.Outcome.HELD_BY_HYSTERESIS,
                    evaluation.candidates(), "Restroom action is temporarily backed off after no suitable spot or reachable path was available");
            return;
        }
        if (winner == NeedType.IDLE && currentActiveGoal == NeedType.IDLE
                && workCoordinator.tryAcceptOrResumeWork(worldTime, evaluation.bestScore())) {
            lastDecisionTrace = new DecisionTrace(
                    worldTime, incumbentGoal, GoalId.WORK, GoalId.WORK,
                    evaluation.bestScore(), evaluation.currentGoalScore(),
                    DecisionTrace.Outcome.APPLIED, evaluation.candidates(),
                    "The agent voluntarily accepted a funded work offer after comparing its personal utility"
            );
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
                    "The highest-scoring goal is already active; no action transition was needed"
            );
            return;
        }

        lastGoalScore = evaluation.currentGoalScore();
        boolean isFree = currentActiveGoal == null || currentActiveGoal == NeedType.IDLE;
        if (GoalSelectionPolicy.shouldReplace(evaluation.bestScore(), lastGoalScore, isFree)) {
            startActionForGoal(winner, evaluation.bestScore());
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
                            ? "The preferred goal passed the replacement policy and its action was started"
                            : "The preferred goal passed arbitration, but no executable action was available; the adapter fell back to idle"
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
                    "The preferred goal did not exceed the incumbent score by the required hysteresis margin; the current action was retained"
            );
        }
    }

    /** Called by the world-scoped scheduler after its global evaluation budget admits this agent. */
    public void evaluateScheduledPlanning() {
        planningCoordinator.evaluateScheduledPlanning();
    }

    public void onActionStarted(AgentAction action) {
        planningCoordinator.onActionStarted(action);
    }

    public void onActionStarted(AgentAction action, foreverlive.modid.domain.agent.NeedId intendedNeed) {
        planningCoordinator.onActionStarted(action, intendedNeed);
    }

    public void onActionFinished(AgentAction action) {
        planningCoordinator.onActionFinished(action);
    }

    public foreverlive.modid.domain.planning.ResourceForecast getLastResourceForecast() {
        return planningCoordinator.lastResourceForecast();
    }

    public java.util.Map<foreverlive.modid.domain.planning.PlanId,
            foreverlive.modid.domain.planning.PlanEvaluation> getLastPlanEvaluations() {
        return planningCoordinator.lastPlanEvaluations();
    }

    /**
     * Developer-directed suggestion, not forced assignment: the selected NPC
     * evaluates the named offer using its own utility policy and may decline it.
     */
    public boolean considerSpecificOffer(String rawOfferId) {
        return workCoordinator.considerSpecificOffer(rawOfferId);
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

    /** Translate a domain goal into its executable action type. */
    private NeedType resolveGoal(GoalId goalId) {
        for (NeedType type : NeedType.values()) {
            if (goalIdFor(type).equals(goalId)) return type;
        }
        return NeedType.IDLE;
    }

    private boolean hasKnownDrinkSource() {
        return npc.memory.getBest(foreverlive.modid.npc.components.memory.MemoryCategory.DROP,
                        foreverlive.modid.npc.components.memory.MemoryTag.WATER).isPresent()
                || npc.memory.getBest(foreverlive.modid.npc.components.memory.MemoryCategory.BLOCKS,
                        foreverlive.modid.npc.components.memory.MemoryTag.WATER).isPresent()
                || npc.memory.getAllByCategory(foreverlive.modid.npc.components.memory.MemoryCategory.BLOCKS).stream()
                        .anyMatch(entry -> entry.hasTag(foreverlive.modid.npc.components.memory.MemoryTag.CHEST)
                                && !entry.hasTag(foreverlive.modid.npc.components.memory.MemoryTag.EMPTY_WATER));
    }

    private boolean hasKnownFoodSource() {
        return npc.memory.getBest(foreverlive.modid.npc.components.memory.MemoryCategory.DROP,
                        foreverlive.modid.npc.components.memory.MemoryTag.FOOD).isPresent()
                || npc.memory.getBest(foreverlive.modid.npc.components.memory.MemoryCategory.BLOCKS,
                        foreverlive.modid.npc.components.memory.MemoryTag.BERRY_BUSH,
                        foreverlive.modid.npc.components.memory.MemoryTag.FOOD).isPresent()
                || npc.memory.getAllByCategory(foreverlive.modid.npc.components.memory.MemoryCategory.BLOCKS).stream()
                        .anyMatch(entry -> entry.hasTag(foreverlive.modid.npc.components.memory.MemoryTag.CHEST)
                                && !entry.hasTag(foreverlive.modid.npc.components.memory.MemoryTag.EMPTY_FOOD));
    }

    private void startActionForGoal(NeedType type, float score) {
        long now = npc.level().getGameTime();
        npc.stopActiveAction(now, "A more important goal replaced the current action");

        if (type == NeedType.SOCIAL) {
            AgentAction action = new AgentAction(npc.actorId(), ActionType.SOCIALIZE, null);
            if (npc.startAction(action, now, "Find a nearby non-hostile NPC and socialize")) {
                setActiveGoal(type, score, now);
                return;
            }
            npc.setNeedValue(NeedType.SOCIAL, 95.0f);
            type = NeedType.IDLE;
        }

        if (type == NeedType.EXPLORE) {
            AgentAction action = new AgentAction(npc.actorId(), ActionType.EXPLORE, null);
            if (npc.startAction(action, now, "Explore the surrounding area")) {
                setActiveGoal(type, score, now);
                return;
            }
            type = NeedType.IDLE;
        }

        if (type == NeedType.HUNGER && startEatingAction(now, score)) return;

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
                setActiveGoal(type, score, now);
                return;
            }
        }

        if (type == NeedType.HUNGER) {
            AgentAction farming = new AgentAction(npc.actorId(), ActionType.FARM_CROPS, null);
            if (npc.startAction(farming, now, "Harvest a remembered mature wheat crop and replant it when possible")) {
                setActiveGoal(type, score, now);
                return;
            }
            AgentAction berries = new AgentAction(npc.actorId(), ActionType.GATHER_BERRIES, null);
            if (npc.startAction(berries, now, "Gather food from a known ripe sweet-berry bush")) {
                setActiveGoal(type, score, now);
                return;
            }
            AgentAction containerFood = new AgentAction(npc.actorId(), ActionType.TAKE_FOOD_FROM_CONTAINER, null);
            if (npc.startAction(containerFood, now, "Inspect a remembered container for food and take available stock")) {
                setActiveGoal(type, score, now);
                return;
            }
            foreverlive.modid.npc.social.SocialRequestService.ensureFoodRequest(npc, now);
            AgentAction socialRequest = new AgentAction(npc.actorId(), ActionType.SOCIALIZE, null);
            if (npc.startAction(socialRequest, now, "Ask a nearby acquaintance for food in a face-to-face conversation")) {
                planningCoordinator.onActionStarted(socialRequest, foreverlive.modid.domain.agent.NeedId.HUNGER);
                setActiveGoal(type, score, now);
                return;
            }
            AgentAction search = new AgentAction(npc.actorId(), ActionType.SEARCH_FOR_FOOD, null);
            if (npc.startAction(search, now, "Search nearby for food sources and update world knowledge")) {
                setActiveGoal(type, score, now);
                return;
            }
        }

        if (type == NeedType.THIRST) {
            foreverlive.modid.npc.social.SocialRequestService.ensureDrinkRequest(npc, now);
            AgentAction socialRequest = new AgentAction(npc.actorId(), ActionType.SOCIALIZE, null);
            if (npc.startAction(socialRequest, now, "Ask a nearby acquaintance for drinking supplies in a face-to-face conversation")) {
                planningCoordinator.onActionStarted(socialRequest, foreverlive.modid.domain.agent.NeedId.THIRST);
                setActiveGoal(type, score, now);
                return;
            }
        }

        ActionType actionType = switch (type) {
            case THIRST -> ActionType.DRINK;
            case POOP -> ActionType.RESTROOM;
            case SLEEP -> ActionType.SLEEP;
            case SAFETY -> ActionType.DEFEND;
            case IDLE -> ActionType.IDLE;
            default -> null;
        };
        if (actionType == null) {
            type = NeedType.IDLE;
            actionType = ActionType.IDLE;
        }
        AgentAction action = new AgentAction(npc.actorId(), actionType, null);
        if (npc.startAction(action, now, "Execute the selected " + type.name().toLowerCase() + " goal")) {
            setActiveGoal(type, score, now);
        } else if (type != NeedType.IDLE) {
            if (type == NeedType.POOP) restroomRetryAfterTick = now + 200L;
            setActiveGoal(NeedType.IDLE, 5.0f, now);
        }
    }

    void setActiveGoal(NeedType type, float score, long now) {
        currentActiveGoal = type;
        lastGoalScore = score;
        npc.agentState().setActiveGoal(new GoalIntent(goalIdFor(type), score, now));
        npc.syncTracker.markDirty(SyncCategory.GOAL);
    }

    void setWorkGoal(float score, long now) {
        currentActiveGoal = NeedType.IDLE;
        lastGoalScore = score;
        npc.agentState().setActiveGoal(new GoalIntent(GoalId.WORK, score, now));
        npc.syncTracker.markDirty(SyncCategory.GOAL);
    }

    float lastGoalScore() {
        return lastGoalScore;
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

    private void updateActiveAction() {
        if (npc.hasRunningAction()) return;
        long now = npc.level().getGameTime();
        if (currentActiveGoal == NeedType.HUNGER && startEatingAction(now, lastGoalScore)) return;
        if (currentActiveGoal != NeedType.IDLE) {
            if (currentActiveGoal == NeedType.HUNGER) hungerRetryAfterTick = now + 100L;
            if (currentActiveGoal == NeedType.THIRST) thirstRetryAfterTick = now + 100L;
            if (currentActiveGoal == NeedType.POOP && npc.getNeedValue(NeedType.POOP) < 100.0f)
                restroomRetryAfterTick = now + 200L;
            setActiveGoal(NeedType.IDLE, 5.0f, now);
        }
        if (currentActiveGoal == NeedType.IDLE) {
            AgentAction idle = new AgentAction(npc.actorId(), ActionType.IDLE, null);
            if (npc.startAction(idle, now, "Continue ordinary idle life while no stronger goal is active")) {
                setActiveGoal(NeedType.IDLE, 5.0f, now);
            }
        }
    }

    public void stopCurrentGoal() {
        npc.stopActiveAction(npc.level().getGameTime(), "The active goal was explicitly stopped");
        currentActiveGoal = NeedType.IDLE;
        npc.agentState().setActiveGoal(new GoalIntent(GoalId.IDLE, 0.0f, npc.level().getGameTime()));
    }
}
