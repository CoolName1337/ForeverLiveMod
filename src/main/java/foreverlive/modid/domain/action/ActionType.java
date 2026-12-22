package foreverlive.modid.domain.action;

import java.util.Objects;

/** Stable domain identity for an executable kind of action, not a Minecraft class. */
public record ActionType(String value) {
    public static final ActionType WOODCUT = new ActionType("action_woodcut");
    public static final ActionType EXPLORE = new ActionType("action_explore");
    public static final ActionType COLLECT_FOOD = new ActionType("action_collect_food");
    public static final ActionType GATHER_BERRIES = new ActionType("action_gather_berries");
    public static final ActionType TAKE_FOOD_FROM_CONTAINER = new ActionType("action_take_food_from_container");
    public static final ActionType EAT_FOOD = new ActionType("action_eat_food");
    public static final ActionType COLLECT_DRINK = new ActionType("action_collect_drink");
    public static final ActionType SOCIALIZE = new ActionType("action_socialize");
    public static final ActionType MOVE_TO = new ActionType("action_move_to");
    public static final ActionType LOOK_AT = new ActionType("action_look_at");
    public static final ActionType BREAK_BLOCK = new ActionType("action_break_block");
    public static final ActionType PLACE_BLOCK = new ActionType("action_place_block");
    public static final ActionType USE_ITEM = new ActionType("action_use_item");
    public static final ActionType PICKUP_ITEM = new ActionType("action_pickup_item");
    public static final ActionType INTERACT_BLOCK = new ActionType("action_interact_block");
    public static final ActionType ATTACK_ENTITY = new ActionType("action_attack_entity");
    public static final ActionType EQUIP_ITEM = new ActionType("action_equip_item");
    public static final ActionType OPEN_CONTAINER = new ActionType("action_open_container");

    public ActionType {
        Objects.requireNonNull(value, "value");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("action type must not be blank");
    }
}
