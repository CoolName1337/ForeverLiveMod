package foreverlive.modid.npc;

import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.NeedId;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.intent.Intent;
import foreverlive.modid.domain.intent.IntentStatus;
import foreverlive.modid.domain.intent.NeedIntentSynchronizer;
import foreverlive.modid.domain.planning.*;
import foreverlive.modid.entities.NpcEntity;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Coordinates the agent's declarative planning lifecycle and bounded resource evaluation.
 *
 * <p>Intent expresses motivation, Objective names the desired result, Plan declares
 * milestones, and AgentAction is the runtime execution unit. This adapter links those
 * records and reflects observed action outcomes back into the plan without allowing
 * planning to bypass normal goal arbitration or the action dispatcher.</p>
 */
public final class AgentPlanningCoordinator {
    private static final long EVALUATION_INTERVAL_TICKS = 1_200L;
    private static final long CONSUMPTION_SAMPLE_INTERVAL_TICKS = 20L;
    private static final long FORECAST_HORIZON_TICKS = 24_000L;
    private static final int MAX_PLANS_PER_AGENT = 64;

    private final NpcEntity npc;
    private final NeedIntentSynchronizer intentSynchronizer = new NeedIntentSynchronizer();
    private final ResourceConsumptionTracker resourceConsumption = new ResourceConsumptionTracker();
    private final ResourceForecastingService forecasting = new ResourceForecastingService();
    private final PlanningEvaluationService evaluator = new PlanningEvaluationService();

    private long nextEvaluationTick;
    private long nextConsumptionSampleTick;
    private ResourceForecast lastResourceForecast;
    private Map<PlanId, PlanEvaluation> lastPlanEvaluations = Map.of();
    private final Map<AgentAction, NeedId> explicitActionNeeds = new IdentityHashMap<>();

    public AgentPlanningCoordinator(NpcEntity npc) {
        this.npc = Objects.requireNonNull(npc, "npc");
    }

    /** Advances the world scheduler and submits this agent at a bounded cadence. */
    public void tick() {
        if (!(npc.level() instanceof ServerLevel level) || !npc.isAlive()) return;
        NpcPlanningScheduler.tick(level);
        long now = level.getGameTime();
        if (now >= nextConsumptionSampleTick) {
            nextConsumptionSampleTick = now + CONSUMPTION_SAMPLE_INTERVAL_TICKS;
            resourceConsumption.observe(npc.resourceStore().snapshot(), now);
        }
        if (now < nextEvaluationTick) return;

        nextEvaluationTick = now + EVALUATION_INTERVAL_TICKS;
        double urgency = npc.agentState().needs().values().stream()
                .mapToDouble(need -> need.getScore()).max().orElse(0.0);
        NpcPlanningScheduler.request(level, npc, urgency);
    }

    /**
     * Refreshes durable need intents and materializes their linked objectives and
     * one-step declarative plans. It never starts an action; NpcBrain still arbitrates.
     */
    public void synchronizeIntentPlans() {
        AgentState agent = npc.agentState();
        long now = npc.level().getGameTime();
        intentSynchronizer.synchronize(agent, now);

        for (Intent intent : agent.intents().active()) {
            // Re-raise the same desired outcome so priority follows current motivation,
            // while preserving the review deadline instead of postponing it every think pass.
            Objective existingObjective = agent.objectives().all().stream()
                    .filter(candidate -> intent.id().equals(candidate.sourceIntentId()))
                    .filter(candidate -> !candidate.status().isTerminal())
                    .findFirst().orElse(null);
            long reviewAt = existingObjective == null ? now + 1_200L : existingObjective.reviewAt();
            Objective objective = agent.raiseObjective(Objective.create(
                    agent.id(), null, intent.id(),
                    titleFor(intent), intent.desiredOutcome(), intent.reason(),
                    horizonFor(intent), intent.motivation(), now, reviewAt));

            boolean hasLivePlan = agent.plans().forObjective(objective.id()).stream()
                    .anyMatch(plan -> !plan.status().isTerminal());
            if (!hasLivePlan) {
                Plan plan = Plan.draft(agent.id(), objective.id(),
                        "Translate durable intent into a milestone executed through ordinary goal arbitration",
                        java.util.List.of(PlanStep.pending("fulfil-intent",
                                intent.desiredOutcome(), intent.reason(), Set.of())), now);
                agent.addPlan(plan.withStatus(PlanStatus.ACTIVE, now));
            }
        }

        for (Objective objective : agent.objectives().all()) {
            if (objective.status().isTerminal() || objective.sourceIntentId() == null) continue;
            Intent source = agent.intents().find(objective.sourceIntentId()).orElse(null);
            if (source == null || !source.status().isTerminal()) continue;

            for (Plan plan : agent.plans().forObjective(objective.id())) {
                if (plan.status().isTerminal()) continue;
                Plan updated = plan;
                if (source.status() == IntentStatus.COMPLETED) {
                    for (PlanStep step : updated.steps()) {
                        if (step.status() == PlanStepStatus.PENDING
                                || step.status() == PlanStepStatus.IN_PROGRESS) {
                            updated = updated.updateStep(step.id(), PlanStepStatus.COMPLETED, now);
                        }
                    }
                    updated = updated.withStatus(PlanStatus.COMPLETED, now);
                } else {
                    updated = updated.withStatus(PlanStatus.ABANDONED, now);
                }
                agent.plans().replace(updated);
            }
            ObjectiveStatus terminal = source.status() == IntentStatus.COMPLETED
                    ? ObjectiveStatus.COMPLETED
                    : source.status() == IntentStatus.EXPIRED ? ObjectiveStatus.EXPIRED : ObjectiveStatus.ABANDONED;
            agent.objectives().transition(objective.id(), terminal, now);
        }
    }

    /** Mark the plan milestone inferred from the action kind as in progress. */
    public void onActionStarted(AgentAction action) {
        markActionStarted(action, needFor(action.type()));
    }

    /** Adds the higher-level need when an action is an intermediate social subtask. */
    public void onActionStarted(AgentAction action, NeedId intendedNeed) {
        if (intendedNeed == null) return;
        explicitActionNeeds.put(action, intendedNeed);
        markActionStarted(action, intendedNeed);
    }

    private void markActionStarted(AgentAction action, NeedId need) {
        if (need == null) return;
        AgentState agent = npc.agentState();
        Intent intent = activeNeedIntent(agent, need);
        if (intent == null) return;
        Objective objective = objectiveFor(agent, intent);
        if (objective == null) return;
        Plan plan = agent.plans().forObjective(objective.id()).stream()
                .filter(candidate -> !candidate.status().isTerminal())
                .findFirst().orElse(null);
        if (plan == null || plan.steps().isEmpty()) return;
        long now = npc.level().getGameTime();
        Plan active = plan.status() == PlanStatus.DRAFT ? plan.withStatus(PlanStatus.ACTIVE, now) : plan;
        PlanStep step = active.steps().getFirst();
        if (step.status() == PlanStepStatus.PENDING && active.readySteps().contains(step)) {
            agent.plans().replace(active.updateStep(step.id(), PlanStepStatus.IN_PROGRESS, now));
        }
    }

    /** Feed the observed result back into every intent that the action served. */
    public void onActionFinished(AgentAction action) {
        NeedId inferred = needFor(action.type());
        NeedId explicit = explicitActionNeeds.remove(action);
        if (inferred != null) finishActionForNeed(action, inferred);
        if (explicit != null && !explicit.equals(inferred)) finishActionForNeed(action, explicit);
    }

    private void finishActionForNeed(AgentAction action, NeedId need) {
        AgentState agent = npc.agentState();
        long now = npc.level().getGameTime();
        if (action.status() == AgentAction.Status.COMPLETED) {
            intentSynchronizer.synchronize(agent, now);
        }

        Intent intent = activeNeedIntent(agent, need);
        if (intent == null) {
            synchronizeIntentPlans();
            return;
        }
        Objective objective = objectiveFor(agent, intent);
        if (objective == null) return;
        Plan plan = agent.plans().forObjective(objective.id()).stream()
                .filter(candidate -> !candidate.status().isTerminal())
                .findFirst().orElse(null);
        if (plan == null || plan.steps().isEmpty()) return;

        PlanStep step = plan.steps().getFirst();
        if (step.status() == PlanStepStatus.IN_PROGRESS) {
            agent.plans().replace(plan.updateStep(step.id(), PlanStepStatus.PENDING, now));
        }
        synchronizeIntentPlans();
    }

    private static Intent activeNeedIntent(AgentState agent, NeedId need) {
        String kind = "need:" + need.value();
        String outcome = "satisfy:" + need.value();
        return agent.intents().active().stream()
                .filter(intent -> intent.kind().equals(kind) && intent.desiredOutcome().equals(outcome))
                .findFirst().orElse(null);
    }

    private static Objective objectiveFor(AgentState agent, Intent intent) {
        return agent.objectives().all().stream()
                .filter(objective -> intent.id().equals(objective.sourceIntentId()))
                .filter(objective -> !objective.status().isTerminal())
                .findFirst().orElse(null);
    }

    private static NeedId needFor(ActionType action) {
        if (ActionType.EAT_FOOD.equals(action) || ActionType.COLLECT_FOOD.equals(action)
                || ActionType.FARM_CROPS.equals(action) || ActionType.GATHER_BERRIES.equals(action)
                || ActionType.TAKE_FOOD_FROM_CONTAINER.equals(action)
                || ActionType.SEARCH_FOR_FOOD.equals(action)) return NeedId.HUNGER;
        if (ActionType.DRINK.equals(action) || ActionType.COLLECT_DRINK.equals(action)) return NeedId.THIRST;
        if (ActionType.SLEEP.equals(action)) return NeedId.SLEEP;
        if (ActionType.RESTROOM.equals(action)) return NeedId.POOP;
        if (ActionType.DEFEND.equals(action)) return NeedId.SAFETY;
        if (ActionType.SOCIALIZE.equals(action)) return NeedId.SOCIAL;
        if (ActionType.EXPLORE.equals(action)) return NeedId.EXPLORE;
        return null;
    }

    private static String titleFor(Intent intent) {
        String need = intent.kind().startsWith("need:") ? intent.kind().substring(5) : intent.kind();
        return "Satisfy " + need;
    }

    private static PlanningHorizon horizonFor(Intent intent) {
        return switch (intent.kind()) {
            case "need:hunger", "need:thirst", "need:poop", "need:safety" -> PlanningHorizon.IMMEDIATE;
            case "need:sleep", "need:social" -> PlanningHorizon.SHORT_TERM;
            default -> PlanningHorizon.MEDIUM_TERM;
        };
    }

    /** Invoked only by NpcPlanningScheduler after its global per-tick budget admits this NPC. */
    public void evaluateScheduledPlanning() {
        if (!(npc.level() instanceof ServerLevel) || !npc.isAlive()) return;

        long now = npc.level().getGameTime();
        lastResourceForecast = forecasting.forecast(
                npc.resourceStore().snapshot(), resourceConsumption, now, FORECAST_HORIZON_TICKS);

        Map<PlanId, PlanEvaluation> evaluations = new LinkedHashMap<>();
        npc.agentState().plans().all().stream()
                .limit(MAX_PLANS_PER_AGENT)
                .filter(plan -> !plan.status().isTerminal())
                .forEach(plan -> evaluations.put(plan.id(),
                        evaluator.evaluate(plan, lastResourceForecast, ResourceBundle.empty())));
        lastPlanEvaluations = Map.copyOf(evaluations);
    }

    public ResourceForecast lastResourceForecast() {
        return lastResourceForecast;
    }

    public Map<PlanId, PlanEvaluation> lastPlanEvaluations() {
        return lastPlanEvaluations;
    }
}
