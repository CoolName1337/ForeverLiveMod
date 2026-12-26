package foreverlive.modid.domain.agent;

import java.util.Objects;

/** Identity of a simulated need, distinct from the goal that may satisfy it. */
public record NeedId(String value) {
    public static final NeedId HUNGER = new NeedId("need_hunger");
    public static final NeedId THIRST = new NeedId("need_thirst");
    public static final NeedId SLEEP = new NeedId("need_sleep");
    public static final NeedId POOP = new NeedId("need_poop");
    public static final NeedId SAFETY = new NeedId("need_safety");
    public static final NeedId SOCIAL = new NeedId("need_social");
    public static final NeedId EXPLORE = new NeedId("need_explore");
    public static final NeedId IDLE = new NeedId("need_idle");

    public NeedId {
        Objects.requireNonNull(value, "value");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("need id must not be blank");
    }

    public static NeedId of(String value) {
        return switch (value) {
            case "need_hunger" -> HUNGER;
            case "need_thirst" -> THIRST;
            case "need_sleep" -> SLEEP;
            case "need_poop" -> POOP;
            case "need_safety" -> SAFETY;
            case "need_social" -> SOCIAL;
            case "need_explore" -> EXPLORE;
            case "need_idle" -> IDLE;
            default -> new NeedId(value);
        };
    }
}
