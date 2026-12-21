package foreverlive.modid.npc;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.planning.PlanEvaluation;
import foreverlive.modid.domain.planning.PlanId;
import foreverlive.modid.domain.planning.PlanningEvaluationService;
import foreverlive.modid.domain.planning.ResourceConsumptionTracker;
import foreverlive.modid.domain.planning.ResourceForecast;
import foreverlive.modid.domain.planning.ResourceForecastingService;
import foreverlive.modid.entities.NpcEntity;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Minecraft-side scheduling and evaluation adapter for an agent's declarative plans.
 *
 * <p>This coordinator deliberately does not select goals or execute actions. The
 * decision engine remains responsible for arbitration, while the action runtime
 * remains responsible for physical execution. Its only job is to maintain a
 * bounded resource forecast and evaluate persisted plan declarations.</p>
 */
public final class AgentPlanningCoordinator {
    private static final long EVALUATION_INTERVAL_TICKS = 1_200L;
    private static final long FORECAST_HORIZON_TICKS = 24_000L;
    private static final int MAX_PLANS_PER_AGENT = 64;

    private final NpcEntity npc;
    private final ResourceConsumptionTracker resourceConsumption = new ResourceConsumptionTracker();
    private final ResourceForecastingService forecasting = new ResourceForecastingService();
    private final PlanningEvaluationService evaluator = new PlanningEvaluationService();

    private long nextEvaluationTick;
    private ResourceForecast lastResourceForecast;
    private Map<PlanId, PlanEvaluation> lastPlanEvaluations = Map.of();

    public AgentPlanningCoordinator(NpcEntity npc) {
        this.npc = Objects.requireNonNull(npc, "npc");
    }

    /** Advances the world scheduler and submits this agent at a bounded cadence. */
    public void tick() {
        if (!(npc.level() instanceof ServerLevel level) || !npc.isAlive()) return;
        NpcPlanningScheduler.tick(level);
        long now = level.getGameTime();
        if (now < nextEvaluationTick) return;

        nextEvaluationTick = now + EVALUATION_INTERVAL_TICKS;
        double urgency = npc.agentState().needs().values().stream()
                .mapToDouble(need -> need.getScore()).max().orElse(0.0);
        NpcPlanningScheduler.request(level, npc, urgency);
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
