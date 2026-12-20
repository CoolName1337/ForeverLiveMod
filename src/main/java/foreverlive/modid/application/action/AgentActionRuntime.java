package foreverlive.modid.application.action;

import foreverlive.modid.domain.action.AgentAction;

/** Runtime boundary used by application services to execute actions on a platform actor. */
public interface AgentActionRuntime {
    boolean start(AgentAction action, long now, String reason);
    void tick(AgentAction action, long now);
    void cancel(AgentAction action, long now, String reason);
}
