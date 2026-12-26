package foreverlive.modid.domain.planning;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import java.util.Objects;
import java.util.Set;

/** Declarative milestone, not an executable Behavior or Action. */
public record PlanStep(String id, String desiredOutcome, String rationale, Set<String> dependsOn,
                       PlanStepStatus status, ResourceBundle requiredResources,
                       ResourceBundle producedResources) {
    public PlanStep {
        id = required(id, "id");
        desiredOutcome = required(desiredOutcome, "desiredOutcome");
        rationale = Objects.requireNonNullElse(rationale, "").trim();
        dependsOn = Set.copyOf(Objects.requireNonNull(dependsOn));
        if (dependsOn.contains(id)) throw new IllegalArgumentException("Plan step cannot depend on itself");
        if (dependsOn.size() > 128) throw new IllegalArgumentException("A plan step cannot have more than 128 dependencies");
        Objects.requireNonNull(status);
        requiredResources = Objects.requireNonNull(requiredResources, "requiredResources");
        producedResources = Objects.requireNonNull(producedResources, "producedResources");
        if (requiredResources.amounts().size() > 64 || producedResources.amounts().size() > 64) {
            throw new IllegalArgumentException("A plan step cannot declare more than 64 resource types per budget");
        }
        for (String dependency : dependsOn) required(dependency, "dependency");
    }

    /** Compatibility constructor for plans that do not yet declare material budgets. */
    public PlanStep(String id, String desiredOutcome, String rationale, Set<String> dependsOn,
                    PlanStepStatus status) {
        this(id, desiredOutcome, rationale, dependsOn, status,
                ResourceBundle.empty(), ResourceBundle.empty());
    }

    public static PlanStep pending(String id, String outcome, String rationale, Set<String> dependencies) {
        return pending(id, outcome, rationale, dependencies, ResourceBundle.empty(), ResourceBundle.empty());
    }

    public static PlanStep pending(String id, String outcome, String rationale, Set<String> dependencies,
                                   ResourceBundle required, ResourceBundle produced) {
        return new PlanStep(id, outcome, rationale, dependencies, PlanStepStatus.PENDING, required, produced);
    }

    public PlanStep withStatus(PlanStepStatus next) {
        return new PlanStep(id, desiredOutcome, rationale, dependsOn, Objects.requireNonNull(next),
                requiredResources, producedResources);
    }

    private static String required(String value, String name) {
        Objects.requireNonNull(value, name);
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " must not be blank");
        return normalized;
    }
}
