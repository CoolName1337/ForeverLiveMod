package foreverlive.modid.npc.persistence;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.planning.*;
import foreverlive.modid.domain.shared.ActorId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Minecraft-independent snapshot of a plan and its dependency/resource graph. */
public record PlanPersistenceEntry(String id, String owner, String objectiveId, String rationale, String status,
        long createdAt, long updatedAt, List<StepEntry> steps) {
    public PlanPersistenceEntry { steps = List.copyOf(steps); }

    public static PlanPersistenceEntry from(Plan plan) {
        return new PlanPersistenceEntry(plan.id().toString(), plan.ownerId().toString(),
                plan.objectiveId().toString(), plan.rationale(), plan.status().name(),
                plan.createdAt(), plan.updatedAt(), plan.steps().stream().map(StepEntry::from).toList());
    }

    public Plan toDomain() {
        return new Plan(PlanId.parse(id), ActorId.parse(owner), ObjectiveId.parse(objectiveId),
                rationale, PlanStatus.valueOf(status), steps.stream().map(StepEntry::toDomain).toList(),
                createdAt, updatedAt);
    }

    public record StepEntry(String id, String outcome, String rationale, List<String> dependencies, String status,
                            Map<String, Long> requiredResources, Map<String, Long> producedResources) {
        public StepEntry {
            dependencies = List.copyOf(dependencies);
            requiredResources = Map.copyOf(requiredResources);
            producedResources = Map.copyOf(producedResources);
        }

        static StepEntry from(PlanStep step) {
            return new StepEntry(step.id(), step.desiredOutcome(), step.rationale(),
                    step.dependsOn().stream().sorted().toList(), step.status().name(),
                    encode(step.requiredResources()), encode(step.producedResources()));
        }

        PlanStep toDomain() {
            return new PlanStep(id, outcome, rationale, Set.copyOf(dependencies), PlanStepStatus.valueOf(status),
                    decode(requiredResources), decode(producedResources));
        }

        private static Map<String, Long> encode(ResourceBundle bundle) {
            return bundle.amounts().entrySet().stream()
                    .collect(Collectors.toUnmodifiableMap(e -> e.getKey().toString(), Map.Entry::getValue));
        }

        private static ResourceBundle decode(Map<String, Long> values) {
            return values.isEmpty() ? ResourceBundle.empty() : ResourceBundle.of(values.entrySet().stream()
                    .collect(Collectors.toMap(e -> new ResourceId(e.getKey()), Map.Entry::getValue)));
        }
    }
}
