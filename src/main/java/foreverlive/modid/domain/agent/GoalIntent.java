package foreverlive.modid.domain.agent;

import java.util.Objects;

/** The agent's current domain-level intention; execution details belong to runtime adapters. */
public record GoalIntent(GoalId id, float motivation, long startedAtTick) {
    public GoalIntent {
        Objects.requireNonNull(id, "id");
        motivation = Float.isFinite(motivation) ? Math.max(0.0f, motivation) : 0.0f;
        startedAtTick = Math.max(0L, startedAtTick);
    }
}
