package foreverlive.modid.domain.observability;

/** Semantic events retained for diagnostics; this is deliberately not a per-tick log. */
public enum SimulationEventType {
    AGENT_REGISTERED,
    NEED_CHANGED,
    GOAL_CHANGED,
    DECISION_CHANGED,
    RESOURCE_CHANGED
}
