package foreverlive.modid.npc.persistence;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.planning.*;
import foreverlive.modid.domain.shared.ActorId;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Minecraft serialization boundary for an agent's private objectives and candidate plans. */
public final class AgentPlanningPersistenceAdapter {
    private static final int MAX_OBJECTIVES = 64;
    private static final int MAX_PLANS = 64;
    private static final int MAX_STEPS_PER_PLAN = 32;
    private static final int MAX_DEPENDENCIES_PER_STEP = 32;

    public void save(AgentState state, ValueOutput out) {
        List<Objective> objectives = state.objectives().all().stream().limit(MAX_OBJECTIVES).toList();
        out.putInt("planning_objective_count", objectives.size());
        for (int i = 0; i < objectives.size(); i++) {
            Objective o = objectives.get(i);
            String k = "planning_objective_" + i + "_";
            out.putString(k + "id", o.id().toString());
            out.putString(k + "owner", o.ownerId().toString());
            out.putString(k + "parent", o.parentId() == null ? "" : o.parentId().toString());
            out.putString(k + "title", o.title());
            out.putString(k + "outcome", o.desiredOutcome());
            out.putString(k + "rationale", o.rationale());
            out.putString(k + "horizon", o.horizon().name());
            out.putFloat(k + "priority", o.priority());
            out.putString(k + "status", o.status().name());
            out.putLong(k + "created", o.createdAt());
            out.putLong(k + "review", o.reviewAt());
            out.putLong(k + "updated", o.updatedAt());
        }

        List<Plan> plans = state.plans().all().stream().limit(MAX_PLANS).toList();
        out.putInt("planning_plan_count", plans.size());
        for (int i = 0; i < plans.size(); i++) {
            Plan p = plans.get(i);
            String k = "planning_plan_" + i + "_";
            out.putString(k + "id", p.id().toString());
            out.putString(k + "owner", p.ownerId().toString());
            out.putString(k + "objective", p.objectiveId().toString());
            out.putString(k + "rationale", p.rationale());
            out.putString(k + "status", p.status().name());
            out.putLong(k + "created", p.createdAt());
            out.putLong(k + "updated", p.updatedAt());
            List<PlanStep> steps = p.steps().stream().limit(MAX_STEPS_PER_PLAN).toList();
            out.putInt(k + "step_count", steps.size());
            for (int j = 0; j < steps.size(); j++) {
                PlanStep step = steps.get(j);
                String sk = k + "step_" + j + "_";
                out.putString(sk + "id", step.id());
                out.putString(sk + "outcome", step.desiredOutcome());
                out.putString(sk + "rationale", step.rationale());
                out.putString(sk + "status", step.status().name());
                List<String> dependencies = step.dependsOn().stream().sorted()
                        .limit(MAX_DEPENDENCIES_PER_STEP).toList();
                out.putInt(sk + "dependency_count", dependencies.size());
                for (int d = 0; d < dependencies.size(); d++)
                    out.putString(sk + "dependency_" + d, dependencies.get(d));
            }
        }
    }

    public void load(AgentState state, ValueInput in) {
        List<Objective> objectives = new ArrayList<>();
        int objectiveCount = Math.clamp(in.getIntOr("planning_objective_count", 0), 0, MAX_OBJECTIVES);
        for (int i = 0; i < objectiveCount; i++) {
            String k = "planning_objective_" + i + "_";
            try {
                String parent = in.getStringOr(k + "parent", "");
                ActorId owner = ActorId.parse(in.getStringOr(k + "owner", ""));
                if (!owner.equals(state.id())) continue;
                objectives.add(new Objective(ObjectiveId.parse(in.getStringOr(k + "id", "")), owner,
                        parent.isBlank() ? null : ObjectiveId.parse(parent),
                        in.getStringOr(k + "title", ""), in.getStringOr(k + "outcome", ""),
                        in.getStringOr(k + "rationale", ""),
                        PlanningHorizon.valueOf(in.getStringOr(k + "horizon", "")),
                        in.getFloatOr(k + "priority", 0.0f),
                        ObjectiveStatus.valueOf(in.getStringOr(k + "status", "")),
                        in.getLongOr(k + "created", 0L), in.getLongOr(k + "review", 0L),
                        in.getLongOr(k + "updated", 0L)));
            } catch (IllegalArgumentException | NullPointerException ignored) {
                // A malformed planning record must not invalidate the rest of the agent.
            }
        }
        try { state.objectives().restore(objectives); }
        catch (IllegalArgumentException ignored) { state.objectives().restore(List.of()); }

        List<Plan> plans = new ArrayList<>();
        int planCount = Math.clamp(in.getIntOr("planning_plan_count", 0), 0, MAX_PLANS);
        for (int i = 0; i < planCount; i++) {
            String k = "planning_plan_" + i + "_";
            try {
                ActorId owner = ActorId.parse(in.getStringOr(k + "owner", ""));
                if (!owner.equals(state.id())) continue;
                int stepCount = Math.clamp(in.getIntOr(k + "step_count", 0), 0, MAX_STEPS_PER_PLAN);
                List<PlanStep> steps = new ArrayList<>(stepCount);
                for (int j = 0; j < stepCount; j++) {
                    String sk = k + "step_" + j + "_";
                    int dependencyCount = Math.clamp(in.getIntOr(sk + "dependency_count", 0),
                            0, MAX_DEPENDENCIES_PER_STEP);
                    Set<String> dependencies = new java.util.LinkedHashSet<>();
                    for (int d = 0; d < dependencyCount; d++)
                        dependencies.add(in.getStringOr(sk + "dependency_" + d, ""));
                    steps.add(new PlanStep(in.getStringOr(sk + "id", ""),
                            in.getStringOr(sk + "outcome", ""),
                            in.getStringOr(sk + "rationale", ""), dependencies,
                            PlanStepStatus.valueOf(in.getStringOr(sk + "status", ""))));
                }
                plans.add(new Plan(PlanId.parse(in.getStringOr(k + "id", "")), owner,
                        ObjectiveId.parse(in.getStringOr(k + "objective", "")),
                        in.getStringOr(k + "rationale", ""),
                        PlanStatus.valueOf(in.getStringOr(k + "status", "")), steps,
                        in.getLongOr(k + "created", 0L), in.getLongOr(k + "updated", 0L)));
            } catch (IllegalArgumentException | NullPointerException ignored) {
                // Skip malformed plan records and continue restoring independent plans.
            }
        }
        try { state.plans().restore(plans); }
        catch (IllegalArgumentException ignored) { state.plans().restore(List.of()); }
    }
}
