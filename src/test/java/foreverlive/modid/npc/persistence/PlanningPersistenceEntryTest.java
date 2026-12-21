package foreverlive.modid.npc.persistence;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.planning.*;
import foreverlive.modid.domain.intent.IntentId;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class PlanningPersistenceEntryTest {
    @Test
    void objectiveRoundTripsAllFieldsIncludingSourceIntentAndParent() {
        ActorId owner = ActorId.random();
        Objective parent = Objective.create(owner, null, "Grow food", "food:more", "",
                PlanningHorizon.STRATEGIC, 90, 10, 500);
        Objective source = Objective.create(owner, parent.id(), IntentId.create(),
                "Expand wheat production", "wheat-output:increase",
                "Forecast indicates future demand", PlanningHorizon.STRATEGIC, 87.5f, 100, 500)
                .withStatus(ObjectiveStatus.SUSPENDED, 200);
        assertEquals(source, ObjectivePersistenceEntry.from(source).toDomain());
    }

    @Test
    void planRoundTripsStepsDependenciesAndResourceBudgets() {
        ResourceId seeds = new ResourceId("minecraft:wheat_seeds");
        ResourceId wheat = new ResourceId("minecraft:wheat");
        Plan plan = Plan.draft(ActorId.random(), ObjectiveId.create(), "Establish a wheat field", List.of(
                PlanStep.pending("prepare", "Prepare soil", "", Set.of(),
                        ResourceBundle.of(Map.of(seeds, 3L)), ResourceBundle.empty()),
                PlanStep.pending("harvest", "Harvest wheat", "", Set.of("prepare"),
                        ResourceBundle.empty(), ResourceBundle.of(Map.of(wheat, 12L))))
                , 100).withStatus(PlanStatus.ACTIVE, 120).updateStep("prepare", PlanStepStatus.COMPLETED, 150);
        assertEquals(plan, PlanPersistenceEntry.from(plan).toDomain());
    }
}
