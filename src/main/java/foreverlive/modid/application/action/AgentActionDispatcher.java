package foreverlive.modid.application.action;

import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Application boundary between domain action lifecycles and platform executors.
 * The dispatcher routes work but never decides which goal an agent should pursue.
 */
public final class AgentActionDispatcher {
    private final Map<ActionType, AgentActionPort> ports = new LinkedHashMap<>();

    public void register(ActionType type, AgentActionPort port) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(port, "port");
        if (ports.putIfAbsent(type, port) != null) {
            throw new IllegalArgumentException("An executor is already registered for " + type.value());
        }
    }

    public boolean canExecute(AgentAction action) {
        Objects.requireNonNull(action, "action");
        AgentActionPort port = ports.get(action.type());
        return port != null && port.canExecute(action);
    }

    public boolean start(AgentAction action, long now, String reason) {
        Objects.requireNonNull(action, "action");
        AgentActionPort port = ports.get(action.type());
        if (port == null || !port.canExecute(action)) return false;
        action.start(now, reason);
        try {
            port.start(action);
            return true;
        } catch (RuntimeException exception) {
            action.fail(now, "Executor failed to start: " + safeMessage(exception));
            throw exception;
        }
    }

    public void tick(AgentAction action) {
        AgentActionPort port = requireRunningPort(action);
        try {
            port.tick(action);
        } catch (RuntimeException exception) {
            port.stop(action, "Executor tick failed");
            action.fail(Math.max(action.startedAt(), action.startedAt()), 
                    "Executor tick failed: " + safeMessage(exception));
            throw exception;
        }
    }

    public void complete(AgentAction action, long now, String reason) {
        requireRunningPort(action);
        action.complete(now, reason);
    }

    public void fail(AgentAction action, long now, String reason) {
        AgentActionPort port = requireRunningPort(action);
        port.stop(action, reason);
        action.fail(now, reason);
    }

    public void cancel(AgentAction action, long now, String reason) {
        AgentActionPort port = requireRunningPort(action);
        port.stop(action, reason);
        action.cancel(now, reason);
    }

    private AgentActionPort requireRunningPort(AgentAction action) {
        Objects.requireNonNull(action, "action");
        if (action.status() != AgentAction.Status.RUNNING) {
            throw new IllegalStateException("Action is not running");
        }
        AgentActionPort port = ports.get(action.type());
        if (port == null) throw new IllegalStateException("No executor registered for " + action.type().value());
        return port;
    }

    private static String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }
}
