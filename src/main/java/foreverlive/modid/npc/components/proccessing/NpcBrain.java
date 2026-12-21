package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.npc.SyncCategory;
import foreverlive.modid.domain.agent.GoalId;
import foreverlive.modid.domain.agent.DecisionTrace;
import foreverlive.modid.domain.agent.GoalIntent;
import foreverlive.modid.domain.intent.NeedIntentSynchronizer;
import foreverlive.modid.domain.planning.ResourceConsumptionTracker;
import foreverlive.modid.domain.planning.ResourceForecast;
import foreverlive.modid.domain.planning.ResourceForecastingService;
import foreverlive.modid.domain.planning.PlanningEvaluationService;
import foreverlive.modid.domain.planning.PlanEvaluation;
import foreverlive.modid.domain.planning.PlanId;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.npc.NpcPlanningScheduler;
import foreverlive.modid.domain.agent.GoalSelectionPolicy;
import foreverlive.modid.application.work.WorkAssignment;
import foreverlive.modid.application.work.WorkExecutionService;
import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluator;
import foreverlive.modid.npc.economy.WorkMarketSavedData;
import foreverlive.modid.npc.economy.WorkProjectSavedData;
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
    private final NeedIntentSynchronizer intentSynchronizer = new NeedIntentSynchronizer();
    private final NpcEntity npc;
    private NeedType currentActiveGoal;
    private float lastGoalScore = 0f;
    private DecisionTrace lastDecisionTrace;
    private long hungerRetryAfterTick;
    private long thirstRetryAfterTick;
    private long restroomRetryAfterTick;
    private long nextWorkOfferCheckTick;
    private WorkAssignment activeWorkAssignment;
    private long nextPlanningEvaluationTick;
    private final ResourceConsumptionTracker resourceConsumption = new ResourceConsumptionTracker();
    private final ResourceForecastingService resourceForecasting = new ResourceForecastingService();
    private final PlanningEvaluationService planningEvaluator = new PlanningEvaluationService();
    private ResourceForecast lastResourceForecast;
    private java.util.Map<PlanId, PlanEvaluation> lastPlanEvaluations = java.util.Map.of();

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
        if (npc.level() instanceof ServerLevel serverLevel) {
            NpcPlanningScheduler.tick(serverLevel);
            long now = serverLevel.getGameTime();
            if (now >= nextPlanningEvaluationTick) {
                nextPlanningEvaluationTick = now + 1_200L;
                double urgency = npc.agentState().needs().values().stream()
                        .mapToDouble(need -> need.getScore()).max().orElse(0.0);
                NpcPlanningScheduler.request(serverLevel, npc, urgency);
            }
        }
        settleFinishedWork(npc.level().getGameTime());
        if (activeWorkAssignment != null) return;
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
        if (npc.level().isClientSide() || activeWorkAssignment != null) return;
        long worldTime = npc.level().getGameTime();
        intentSynchronizer.synchronize(npc.agentState(), worldTime);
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
                && tryAcceptOrResumeWork(worldTime, evaluation.bestScore())) {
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

    /**
     * Called only by the world-scoped scheduler. Forecasting is deliberately
     * separated from ordinary goal arbitration and has a hard global budget.
     */
    public void evaluateScheduledPlanning() {
        if (!(npc.level() instanceof ServerLevel) || !npc.isAlive()) return;
        long now = npc.level().getGameTime();
        var snapshot = npc.resourceStore().snapshot();
        lastResourceForecast = resourceForecasting.forecast(snapshot, resourceConsumption, now, 24_000L);
        java.util.Map<PlanId, PlanEvaluation> evaluations = new java.util.LinkedHashMap<>();
        for (var plan : npc.agentState().plans().all().stream().limit(64).toList()) {
            if (plan.status().isTerminal()) continue;
            // Material budgets become plan metadata in the next planning slice.
            // Do not invent costs while existing plans contain only outcome dependencies.
            evaluations.put(plan.id(), planningEvaluator.evaluate(
                    plan, lastResourceForecast, ResourceBundle.empty()));
        }
        lastPlanEvaluations = java.util.Map.copyOf(evaluations);
    }

    public ResourceForecast getLastResourceForecast() {
        return lastResourceForecast;
    }

    public java.util.Map<PlanId, PlanEvaluation> getLastPlanEvaluations() {
        return lastPlanEvaluations;
    }

    /**
     * Developer-directed suggestion, not forced assignment: the selected NPC
     * evaluates the named offer using its own utility policy and may decline it.
     */
    public boolean considerSpecificOffer(String rawOfferId) {
        if (!(npc.level() instanceof ServerLevel level)) return false;
        if (activeWorkAssignment != null || (npc.hasRunningAction() && !npc.isIdleActionRunning())) return false;
        long now = level.getGameTime();
        var marketData = WorkMarketSavedData.get(level);
        var board = marketData.board();
        foreverlive.modid.domain.economy.work.WorkOfferId offerId;
        try {
            offerId = new foreverlive.modid.domain.economy.work.WorkOfferId(
                    java.util.UUID.fromString(rawOfferId));
        } catch (IllegalArgumentException invalidId) {
            return false;
        }
        if (!board.openOfferIds().contains(offerId)) return false;
        var offer = board.allOffers().stream().filter(candidate -> candidate.id().equals(offerId))
                .findFirst().orElse(null);
        if (offer == null || offer.issuerId().equals(npc.actorId())) return false;
        var issuerStore = findNpcStore(level, offer.issuerId());
        if (issuerStore.isEmpty()) return false;
        var service = new WorkExecutionService(board, new WorkOfferEvaluator(),
                WorkProjectSavedData.get(level).board());
        boolean committed = board.contractsFor(npc.actorId()).stream()
                .anyMatch(WorkContract::isActive);
        var evaluation = service.evaluate(npc.agentState(), offer, npc.resourceStore().snapshot(), committed);
        if (!evaluation.acceptable()) {
            ServerSimulationObservability.get(level).eventJournal().append(now, npc.actorId(),
                    SimulationEventType.DECISION_CHANGED, offer.title(),
                    "Player suggested offer; NPC declined: " + evaluation.explanation());
            return false;
        }
        if (npc.isIdleActionRunning()) {
            npc.stopActiveAction(now, "Yielding idle activity to a player-suggested offer under consideration");
        }
        var accepted = service.acceptBacked(npc.agentState(), offer, npc.resourceStore(), issuerStore.get(), now);
        if (accepted.isEmpty() || !service.start(accepted.get(), npc, now)) {
            restartIdleAction(now);
            return false;
        }
        activeWorkAssignment = accepted.get();
        marketData.markChanged();
        recordWorkEvent(level, SimulationEventType.WORK_OFFER_ACCEPTED, accepted.get().contract(),
                "Accepted after player suggestion; NPC utility: " + evaluation.explanation());
        setWorkGoal(lastGoalScore, now);
        return true;
    }

    /**
     * An idle agent may independently inspect the shared market. No system assigns
     * it a profession: it compares offers, checks the issuer's physical escrow,
     * and accepts only one contract it considers worthwhile.
     */
    private boolean tryAcceptOrResumeWork(long now, float idleScore) {
        if (!(npc.level() instanceof ServerLevel serverLevel) || now < nextWorkOfferCheckTick) return false;
        nextWorkOfferCheckTick = now + 100L;

        WorkMarketSavedData market = WorkMarketSavedData.get(serverLevel);
        var board = market.board();
        WorkExecutionService service = new WorkExecutionService(
                board, new WorkOfferEvaluator(), WorkProjectSavedData.get(serverLevel).board());

        // A persisted active agreement takes precedence over new opportunities.
        WorkContract existing = board.contractsFor(npc.actorId()).stream()
                .filter(contract -> contract.workerId().equals(npc.actorId()) && contract.isActive())
                .findFirst().orElse(null);
        if (existing != null) {
            var issuer = findNpcStore(serverLevel, existing.issuerId());
            if (issuer.isEmpty()) return false;
            WorkAssignment resumed = service.resume(existing, npc.resourceStore(), issuer.get()).orElseThrow();
            if (service.start(resumed, npc, now)) {
                activeWorkAssignment = resumed;
                market.markChanged();
                recordWorkEvent(serverLevel, SimulationEventType.WORK_CONTRACT_RESUMED, existing,
                        "Resumed accepted work after world reload");
                setWorkGoal(idleScore, now);
                return true;
            }
            market.markChanged();
            return false;
        }

        var openIdsBeforeExpiry = board.openOfferIds();
        var offers = board.openOffers(now);
        if (!openIdsBeforeExpiry.equals(board.openOfferIds())) market.markChanged();
        if (offers.isEmpty()) return false;
        var resources = npc.resourceStore().snapshot();
        boolean hasWorthwhileOffer = offers.stream().anyMatch(offer ->
                !offer.issuerId().equals(npc.actorId())
                        && service.evaluate(npc.agentState(), offer, resources, false).acceptable()
                        && findNpcStore(serverLevel, offer.issuerId()).isPresent());
        if (!hasWorthwhileOffer) return false;

        if (npc.isIdleActionRunning()) {
            npc.stopActiveAction(now, "Idle activity yielded to an independently accepted work offer");
        }
        var accepted = service.considerBestOffer(npc.agentState(), npc.resourceStore(),
                issuerId -> findNpcStore(serverLevel, issuerId), now);
        if (accepted.isEmpty()) {
            restartIdleAction(now);
            return false;
        }

        WorkAssignment assignment = accepted.get();
        if (!service.start(assignment, npc, now)) {
            market.markChanged();
            restartIdleAction(now);
            return false;
        }
        activeWorkAssignment = assignment;
        market.markChanged();
        recordWorkEvent(serverLevel, SimulationEventType.WORK_OFFER_ACCEPTED, assignment.contract(),
                "Voluntarily accepted offer; reward escrowed: " + assignment.contract().offer().reward()
                        + "; expected output: " + assignment.contract().offer().expectedOutput());
        setWorkGoal(idleScore, now);
        return true;
    }

    private NpcEntity findNpcEntity(ServerLevel level, foreverlive.modid.domain.shared.ActorId actorId) {
        for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
            if (entity instanceof NpcEntity other && other.isAlive() && other.actorId().equals(actorId)) return other;
        }
        return null;
    }

    private java.util.Optional<foreverlive.modid.domain.economy.resource.ResourceStore> findNpcStore(
            ServerLevel level, foreverlive.modid.domain.shared.ActorId actorId) {
        NpcEntity entity = findNpcEntity(level, actorId);
        return entity == null ? java.util.Optional.empty() : java.util.Optional.of(entity.resourceStore());
    }

    private void recordWorkEvent(ServerLevel level, SimulationEventType type, WorkContract contract, String summary) {
        ServerSimulationObservability.get(level).eventJournal().append(
                level.getGameTime(), npc.actorId(), type, contract.offer().title(),
                summary + " [contract=" + contract.id() + ", issuer=" + contract.issuerId() + "]");
    }
    private void restartIdleAction(long now) {
        if (!npc.hasRunningAction()) {
            AgentAction idle = new AgentAction(npc.actorId(), ActionType.IDLE, null);
            if (npc.startAction(idle, now, "Remain available while no worthwhile work offer is accepted")) {
                setActiveGoal(NeedType.IDLE, 5.0f, now);
            }
        }
    }

    private void setWorkGoal(float score, long now) {
        currentActiveGoal = NeedType.IDLE;
        lastGoalScore = score;
        npc.agentState().setActiveGoal(new GoalIntent(GoalId.WORK, score, now));
        npc.syncTracker.markDirty(SyncCategory.GOAL);
    }

    private void settleFinishedWork(long now) {
        WorkAssignment assignment = activeWorkAssignment;
        if (assignment == null) return;
        WorkExecutionService service;
        if (!(npc.level() instanceof ServerLevel serverLevel)) return;
        WorkMarketSavedData market = WorkMarketSavedData.get(serverLevel);
        NpcEntity issuerEntity = findNpcEntity(serverLevel, assignment.contract().issuerId());
        if (issuerEntity == null) return;
        if (assignment.action().status() == AgentAction.Status.COMPLETED
                && !assignment.contract().offer().expectedOutput().isEmpty()
                && npc.distanceToSqr(issuerEntity) > 9.0) {
            AgentAction transport = new AgentAction(npc.actorId(), ActionType.TRANSPORT,
                    assignment.contract().id());
            if (npc.startAction(transport, now, "Carry contracted output to " + issuerEntity.getNpcName())) {
                activeWorkAssignment = new WorkAssignment(assignment.contract(), transport, assignment.escrow());
                setWorkGoal(lastGoalScore, now);
            } else {
                nextWorkOfferCheckTick = now + 20L;
            }
            return;
        }
        service = new WorkExecutionService(market.board(), new WorkOfferEvaluator(),
                WorkProjectSavedData.get(serverLevel).board());

        try {
            switch (assignment.action().status()) {
                case RUNNING, REQUESTED -> { return; }
                case COMPLETED -> {
                    service.complete(assignment, now, assignment.action().explanation(),
                            event -> RelationshipGraphSavedData.get(serverLevel.getServer()).record(event));
                    WorkProjectSavedData.get(serverLevel).markChanged();
                    recordWorkEvent(serverLevel, SimulationEventType.WORK_CONTRACT_COMPLETED, assignment.contract(),
                            assignment.action().explanation());
                }
                case FAILED -> {
                    service.fail(assignment, now, assignment.action().explanation());
                    recordWorkEvent(serverLevel, SimulationEventType.WORK_CONTRACT_FAILED, assignment.contract(),
                            assignment.action().explanation());
                }
                case CANCELLED -> {
                    service.cancel(assignment, now, assignment.action().explanation());
                    recordWorkEvent(serverLevel, SimulationEventType.WORK_CONTRACT_CANCELLED, assignment.contract(),
                            assignment.action().explanation());
                }
            }
            market.markChanged();
            activeWorkAssignment = null;
            setActiveGoal(NeedType.IDLE, 5.0f, now);
        } catch (IllegalStateException settlementPending) {
            // Keep the contract and escrow alive. A full inventory or delayed delivery
            // can be retried without paying twice or losing the issuer's reserved reward.
            nextWorkOfferCheckTick = now + 20L;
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
                setActiveGoal(type, score, now);
                return;
            }
            AgentAction search = new AgentAction(npc.actorId(), ActionType.SEARCH_FOR_FOOD, null);
            if (npc.startAction(search, now, "Search nearby for food sources and update world knowledge")) {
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

    private void setActiveGoal(NeedType type, float score, long now) {
        currentActiveGoal = type;
        lastGoalScore = score;
        npc.agentState().setActiveGoal(new GoalIntent(goalIdFor(type), score, now));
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
