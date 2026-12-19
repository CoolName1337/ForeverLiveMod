package foreverlive.modid.application.action;

import foreverlive.modid.domain.action.AgentAction;

/**
 * Outbound port implemented by a platform adapter. Implementations translate
 * a domain action into navigation, world interaction, animation, and inventory
 * changes, then report actual outcomes to the application layer.
 */
public interface AgentActionPort {
    boolean canExecute(AgentAction action);
    void start(AgentAction action);
    void tick(AgentAction action);
    void stop(AgentAction action, String reason);
}
