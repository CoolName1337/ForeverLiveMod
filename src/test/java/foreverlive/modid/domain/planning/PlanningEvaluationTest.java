package foreverlive.modid.domain.planning;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class PlanningEvaluationTest {
    private static final ResourceId BREAD = new ResourceId("minecraft:bread");

    @Test
    void forecastsDepletionFromObservedInventorySnapshots() {
        ResourceConsumptionTracker tracker = new ResourceConsumptionTracker();
        ResourceForecastingService service = new ResourceForecastingService();
        service.forecast(new ResourceSnapshot(1, ResourceBundle.of(Map.of(BREAD, 10L))), tracker, 100, 20);
        ResourceForecast forecast = service.forecast(
                new ResourceSnapshot(2, ResourceBundle.of(Map.of(BREAD, 8L))), tracker, 110, 20);
        ResourceForecast.Entry bread = forecast.forResource(BREAD);
        assertEquals(8L, bread.currentStock());
        assertEquals(4L, bread.projectedStock());
        assertEquals(0.2, bread.unitsConsumedPerTick(), 0.0001);
        assertEquals(1, bread.observations());
    }

    @Test
    void resourceRestockingDoesNotBecomeNegativeConsumption() {
        ResourceConsumptionTracker tracker = new ResourceConsumptionTracker();
        ResourceForecastingService service = new ResourceForecastingService();
        service.forecast(new ResourceSnapshot(1, ResourceBundle.of(Map.of(BREAD, 4L))), tracker, 10, 100);
        ResourceForecast forecast = service.forecast(
                new ResourceSnapshot(2, ResourceBundle.of(Map.of(BREAD, 12L))), tracker, 20, 100);
        assertEquals(12L, forecast.forResource(BREAD).projectedStock());
        assertEquals(0.0, forecast.forResource(BREAD).unitsConsumedPerTick(), 0.0001);
    }

    @Test
    void evaluatesPlanAgainstProjectedRatherThanCurrentStock() {
        Plan plan = Plan.draft(ActorId.random(), ObjectiveId.create(), "Maintain food reserve",
                List.of(PlanStep.pending("gather", "Gather food", "", Set.of())), 0);
        ResourceForecast forecast = new ResourceForecast(2, 10, 100,
                Map.of(BREAD, new ResourceForecast.Entry(8, 2, 0.06, 2, 0.5)));
        PlanEvaluation evaluation = new PlanningEvaluationService().evaluate(
                plan, forecast, ResourceBundle.of(Map.of(BREAD, 3L)));
        assertFalse(evaluation.resourceFeasible());
        assertEquals(1L, evaluation.shortfall().amountOf(BREAD));
        assertEquals(2.0 / 3.0, evaluation.resourceCoverage(), 0.0001);
    }

    @Test
    void reserveHysteresisUsesProjectedStockAndRestoresToTarget() {
        PlanningEvaluationService evaluator = new PlanningEvaluationService();
        ResourceForecast low = new ResourceForecast(1, 0, 100,
                Map.of(BREAD, new ResourceForecast.Entry(10, 3, 0.07, 2, 0.5)));
        var start = evaluator.evaluateReserve(low, BREAD, 0, 0, 8, 4, false);
        assertTrue(start.replenishmentRequired());
        assertEquals(5L, start.amountToAcquire());
        var active = evaluator.evaluateReserve(low, BREAD, 0, 0, 8, 4, true);
        assertTrue(active.replenishmentRequired());
        assertEquals(5L, active.amountToAcquire());
        ResourceForecast restored = new ResourceForecast(2, 10, 100,
                Map.of(BREAD, new ResourceForecast.Entry(12, 9, 0.03, 3, 0.75)));
        assertFalse(evaluator.evaluateReserve(restored, BREAD, 0, 0, 8, 4, true)
                .replenishmentRequired());
    }

    @Test
    void evaluationIsNonBindingAndReportsBlockedSteps() {
        Plan plan = Plan.draft(ActorId.random(), ObjectiveId.create(), "Build a shelter",
                List.of(PlanStep.pending("a", "Gather wood", "", Set.of()),
                        PlanStep.pending("b", "Build shelter", "", Set.of("a"))), 0);
        ResourceForecast forecast = new ResourceForecast(1, 0, 100, Map.of());
        PlanEvaluation evaluation = new PlanningEvaluationService().evaluate(
                plan, forecast, ResourceBundle.empty());
        assertTrue(evaluation.resourceFeasible());
        assertEquals(0.5, evaluation.readiness(), 0.0001);
        assertEquals(85.0, evaluation.score(), 0.0001);
        assertEquals(1, plan.readySteps().size());
    }
}
