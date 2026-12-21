package foreverlive.modid.domain.action;

import java.util.Objects;

/** Stable domain identity for an executable kind of action, not a Minecraft class. */
public record ActionType(String value) {
    public static final ActionType WOODCUT = new ActionType("action_woodcut");
    public static final ActionType EXPLORE = new ActionType("action_explore");
    public static final ActionType SEARCH_FOR_FOOD = new ActionType("action_search_for_food");
    public static final ActionType COLLECT_FOOD = new ActionType("action_collect_food");
    public static final ActionType GATHER_BERRIES = new ActionType("action_gather_berries");
    public static final ActionType TAKE_FOOD_FROM_CONTAINER = new ActionType("action_take_food_from_container");
    public static final ActionType EAT_FOOD = new ActionType("action_eat_food");
    public static final ActionType COLLECT_DRINK = new ActionType("action_collect_drink");
    public static final ActionType SOCIALIZE = new ActionType("action_socialize");
    public static final ActionType DRINK = new ActionType("action_drink");
    public static final ActionType RESTROOM = new ActionType("action_restroom");
    public static final ActionType SLEEP = new ActionType("action_sleep");
    public static final ActionType DEFEND = new ActionType("action_defend");
    public static final ActionType IDLE = new ActionType("action_idle");
    public static final ActionType BUILD_SHELTER = new ActionType("action_build_shelter");
    public static final ActionType BUILD_CAMPFIRE = new ActionType("action_build_campfire");
    public static final ActionType TRANSPORT = new ActionType("action_transport");
    public static final ActionType FARM_CROPS = new ActionType("action_farm_crops");

    public ActionType {
        Objects.requireNonNull(value, "value");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("action type must not be blank");
    }
}
