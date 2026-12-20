package foreverlive.modid.domain.action;

import java.util.Objects;

/** Stable domain identity for an executable kind of action, not a Minecraft class. */
public record ActionType(String value) {
    public static final ActionType WOODCUT = new ActionType("action_woodcut");
    public static final ActionType EXPLORE = new ActionType("action_explore");
    public static final ActionType COLLECT_FOOD = new ActionType("action_collect_food");
    public static final ActionType COLLECT_DRINK = new ActionType("action_collect_drink");
    public static final ActionType SOCIALIZE = new ActionType("action_socialize");
    public static final ActionType COLLECT_FOOD = new ActionType("action_collect_food");
    public static final ActionType COLLECT_DRINK = new ActionType("action_collect_drink");

    public ActionType {
        Objects.requireNonNull(value, "value");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("action type must not be blank");
    }
}
