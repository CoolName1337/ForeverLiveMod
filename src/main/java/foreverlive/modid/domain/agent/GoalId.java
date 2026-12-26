package foreverlive.modid.domain.agent;

import java.util.Objects;

/** Stable, Minecraft-independent identity for an intention, not for a need or entity kind. */
public record GoalId(String value) {
    public static final GoalId IDLE = new GoalId("goal_idle");
    public static final GoalId SLEEP = new GoalId("goal_sleep");
    public static final GoalId SAFETY = new GoalId("goal_seek_safety");
    public static final GoalId EAT = new GoalId("goal_eat");
    public static final GoalId DRINK = new GoalId("goal_drink");
    public static final GoalId RESTROOM = new GoalId("goal_use_restroom");
    public static final GoalId SOCIALIZE = new GoalId("goal_socialize");
    public static final GoalId EXPLORE = new GoalId("goal_explore");
    public static final GoalId WORK = new GoalId("goal_work");

    public GoalId {
        Objects.requireNonNull(value, "value");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("goal id must not be blank");
    }

    public static GoalId of(String value) { return new GoalId(value); }

    @Override public String toString() { return value; }
}
