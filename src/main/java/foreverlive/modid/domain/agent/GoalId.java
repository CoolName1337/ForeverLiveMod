package foreverlive.modid.domain.agent;

import java.util.Objects;

/**
 * Stable, Minecraft-independent identity for an agent goal.
 *
 * <p>Goal identifiers are deliberately open-ended: new domain modules can introduce goals
 * without extending a shared enum or teaching the domain about Minecraft entity types.</p>
 */
public record GoalId(String value) {
    public static final GoalId IDLE = new GoalId("need_idle");
    public static final GoalId SLEEP = new GoalId("need_sleep");
    public static final GoalId SAFETY = new GoalId("need_safety");

    public GoalId {
        Objects.requireNonNull(value, "value");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("goal id must not be blank");
    }

    public static GoalId of(String value) {
        return new GoalId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
