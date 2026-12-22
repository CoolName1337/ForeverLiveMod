package foreverlive.modid.domain.planning;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.resource.ResourceReservePolicy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Scores a candidate against projected resources and currently unblocked steps. */
public final class PlanningEvaluationService {
    public PlanEvaluation evaluate(Plan plan, ResourceForecast forecast, ResourceBundle requiredResources) {
        Objects.requireNonNull(plan);
        Objects.requireNonNull(forecast);
        Objects.requireNonNull(requiredResources);

        Map<ResourceId, Long> stock = new LinkedHashMap<>();
        forecast.resources().forEach((id, entry) -> stock.put(id, entry.projectedStock()));
        Map<ResourceId, Long> shortfalls = new LinkedHashMap<>();
        Map<ResourceId, Long> totalRequirements = new LinkedHashMap<>();

        consume(requiredResources, stock, shortfalls, totalRequirements);
        for (PlanStep step : topologicalOrder(plan.steps())) {
            if (step.status() == PlanStepStatus.COMPLETED || step.status() == PlanStepStatus.SKIPPED) continue;
            if (step.status() == PlanStepStatus.PENDING) {
                consume(step.requiredResources(), stock, shortfalls, totalRequirements);
            }
            // Pending and in-progress milestones may provide inputs to dependent future milestones.
            add(stock, step.producedResources());
        }

        long totalRequired = totalRequirements.values().stream().reduce(0L, PlanningEvaluationService::saturatingAdd);
        long totalShortfall = shortfalls.values().stream().reduce(0L, PlanningEvaluationService::saturatingAdd);
        double coverage = totalRequired == 0L ? 1.0
                : Math.max(0.0, (double) (totalRequired - Math.min(totalRequired, totalShortfall)) / totalRequired);
        double readiness = plan.steps().isEmpty() ? 1.0
                : (double) plan.readySteps().size() / plan.steps().size();
        boolean feasible = shortfalls.isEmpty();
        double score = Math.clamp(coverage * 70.0 + readiness * 30.0, 0.0, 100.0);
        String explanation = feasible
                ? "Projected resources cover declared step costs; " + plan.readySteps().size()
                    + " of " + plan.steps().size() + " steps are currently unblocked"
                : "Projected resources are short by " + shortfalls + " across the remaining plan steps";
        return new PlanEvaluation(plan.id(), feasible, coverage, readiness, score,
                shortfalls.isEmpty() ? ResourceBundle.empty() : ResourceBundle.of(shortfalls), explanation);
    }

    /** Applies reorder/target hysteresis to projected stock, not just today's inventory. */
    public ResourceReservePolicy.Decision evaluateReserve(ResourceForecast forecast, ResourceId resource,
            long committed, long incoming, long targetReserve, long reorderPoint,
            boolean replenishmentAlreadyActive) {
        Objects.requireNonNull(forecast);
        Objects.requireNonNull(resource);
        return ResourceReservePolicy.evaluate(forecast.forResource(resource).projectedStock(),
                committed, incoming, targetReserve, reorderPoint, replenishmentAlreadyActive);
    }

    private static void consume(ResourceBundle required, Map<ResourceId, Long> stock,
                                Map<ResourceId, Long> shortfalls, Map<ResourceId, Long> totalRequirements) {
        required.amounts().forEach((id, amount) -> {
            totalRequirements.merge(id, amount, PlanningEvaluationService::saturatingAdd);
            long available = stock.getOrDefault(id, 0L);
            long consumed = Math.min(available, amount);
            stock.put(id, available - consumed);
            if (consumed < amount) shortfalls.merge(id, amount - consumed,
                    PlanningEvaluationService::saturatingAdd);
        });
    }

    private static void add(Map<ResourceId, Long> stock, ResourceBundle produced) {
        produced.amounts().forEach((id, amount) ->
                stock.merge(id, amount, PlanningEvaluationService::saturatingAdd));
    }

    /** Stable topological ordering; input order breaks ties between independent milestones. */
    private static List<PlanStep> topologicalOrder(List<PlanStep> steps) {
        Map<String, PlanStep> byId = new LinkedHashMap<>();
        steps.forEach(step -> byId.put(step.id(), step));
        Set<String> emitted = new LinkedHashSet<>();
        List<PlanStep> ordered = new ArrayList<>(steps.size());
        while (ordered.size() < steps.size()) {
            boolean progressed = false;
            for (PlanStep step : steps) {
                if (!emitted.contains(step.id()) && emitted.containsAll(step.dependsOn())) {
                    emitted.add(step.id());
                    ordered.add(step);
                    progressed = true;
                }
            }
            if (!progressed) throw new IllegalArgumentException("Plan contains unresolved or cyclic dependencies");
        }
        return List.copyOf(ordered);
    }

    private static long saturatingAdd(long left, long right) {
        return Long.MAX_VALUE - left < right ? Long.MAX_VALUE : left + right;
    }
}
