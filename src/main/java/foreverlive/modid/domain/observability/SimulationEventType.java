package foreverlive.modid.domain.observability;

/** Semantic events retained for diagnostics; this is deliberately not a per-tick log. */
public enum SimulationEventType {
    AGENT_REGISTERED,
    AGENT_REMOVED,
    AGENT_DIED,
    NEED_CHANGED,
    GOAL_CHANGED,
    DECISION_CHANGED,
    RESOURCE_CHANGED,
    ACTION_STARTED,
    ACTION_COMPLETED,
    ACTION_FAILED,
    ACTION_CANCELLED,
    SOCIAL_INTERACTION,
    SOCIAL_REQUEST,
    WORK_OFFER_ACCEPTED,
    WORK_CONTRACT_RESUMED,
    WORK_CONTRACT_COMPLETED,
    WORK_CONTRACT_FAILED,
    WORK_CONTRACT_CANCELLED
}
