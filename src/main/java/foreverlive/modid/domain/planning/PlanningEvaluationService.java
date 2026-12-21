package foreverlive.modid.domain.planning;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.resource.ResourceReservePolicy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Scores a candidate against projected resources and currently unblocked steps. */
public final class PlanningEvaluationService {
    public PlanEvaluation evaluate(Plan plan, ResourceForecast forecast, ResourceBundle requiredResources) {
        Objects.requireNonNull(plan);
        Objects.requireNonNull(forecast);
        Objects.requireNonNull(requiredResources);
        Map<ResourceId, Long> shortfalls = new LinkedHashMap<>();
        long totalRequired = 0L;
        long covered = 0L;
        for (var requirement : requiredResources.amounts().entrySet()) {
            long required = requirement.getValue();
            long available = forecast.forResource(requirement.getKey()).projectedStock();
            totalRequired = saturatingAdd(totalRequired, required);
            covered = saturatingAdd(covered, Math.min(required, available));
            if (available < required) shortfalls.put(requirement.getKey(), required - available);
        }
        double coverage = totalRequired == 0L ? 1.0 : (double) covered / totalRequired;
        double readiness = plan.steps().isEmpty() ? 1.0
                : (double) plan.readySteps().size() / plan.steps().size();
        boolean feasible = shortfalls.isEmpty();
        double score = Math.clamp(coverage * 70.0 + readiness * 30.0, 0.0, 100.0);
        String explanation = feasible
                ? "Projected resources cover the declared requirements; " + plan.readySteps().size()
                    + " of " + plan.steps().size() + " steps are currently unblocked"
                : "Projected resource shortages make this plan infeasible within the forecast horizon";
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

    private static long saturatingAdd(long left, long right) {
        return Long.MAX_VALUE - left < right ? Long.MAX_VALUE : left + right;
    }
}
