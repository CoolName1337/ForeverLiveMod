package foreverlive.modid.domain.action;

import foreverlive.modid.domain.economy.work.WorkContractId;
import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;
import java.util.Map;
import java.util.UUID;

/**
 * Domain lifecycle of an action selected to fulfil an intention or contract.
 * It contains no entity, block, navigation, or other Minecraft runtime object.
 */
public final class AgentAction {
    public enum Status { REQUESTED, RUNNING, COMPLETED, FAILED, CANCELLED }

    private final UUID id;
    private final ActorId actorId;
    private final ActionType type;
    private final WorkContractId contractId;
    private final Map<String, String> parameters;
    private Status status = Status.REQUESTED;
    private long startedAt = -1L;
    private long finishedAt = -1L;
    private String explanation = "Waiting for an execution adapter";

    public AgentAction(ActorId actorId, ActionType type, WorkContractId contractId) {
        this(UUID.randomUUID(), actorId, type, contractId, Map.of());
    }

    public AgentAction(UUID id, ActorId actorId, ActionType type, WorkContractId contractId) {
        this(id, actorId, type, contractId, Map.of());
    }

    public AgentAction(ActorId actorId, ActionType type, WorkContractId contractId, Map<String, String> parameters) {
        this(UUID.randomUUID(), actorId, type, contractId, parameters);
    }

    public AgentAction(UUID id, ActorId actorId, ActionType type, WorkContractId contractId, Map<String, String> parameters) {
        this.id = Objects.requireNonNull(id, "id");
        this.actorId = Objects.requireNonNull(actorId, "actorId");
        this.type = Objects.requireNonNull(type, "type");
        this.contractId = contractId;
        this.parameters = Map.copyOf(Objects.requireNonNull(parameters, "parameters"));
    }

    public UUID id() { return id; }
    public ActorId actorId() { return actorId; }
    public ActionType type() { return type; }
    public WorkContractId contractId() { return contractId; }
    public Map<String, String> parameters() { return parameters; }
    public String parameter(String key) { return parameters.get(key); }
    public int intParameter(String key, int fallback) { try { return Integer.parseInt(parameters.get(key)); } catch (RuntimeException ignored) { return fallback; } }
    public double doubleParameter(String key, double fallback) { try { return Double.parseDouble(parameters.get(key)); } catch (RuntimeException ignored) { return fallback; } }
    public Status status() { return status; }
    public long startedAt() { return startedAt; }
    public long finishedAt() { return finishedAt; }
    public String explanation() { return explanation; }

    public void start(long now, String reason) {
        if (status != Status.REQUESTED) throw new IllegalStateException("Action is not awaiting execution");
        if (now < 0L) throw new IllegalArgumentException("now must not be negative");
        status = Status.RUNNING;
        startedAt = now;
        explanation = requireText(reason);
    }

    public void complete(long now, String reason) { finish(now, Status.COMPLETED, reason); }
    public void fail(long now, String reason) { finish(now, Status.FAILED, reason); }

    /** Rejects an action before execution when no compatible platform executor is available. */
    public void reject(long now, String reason) {
        if (status != Status.REQUESTED) throw new IllegalStateException("Only a requested action can be rejected");
        if (now < 0L) throw new IllegalArgumentException("now must not be negative");
        status = Status.FAILED;
        finishedAt = now;
        explanation = requireText(reason);
    }
    public void cancel(long now, String reason) { finish(now, Status.CANCELLED, reason); }

    private void finish(long now, Status result, String reason) {
        if (status != Status.RUNNING) throw new IllegalStateException("Only a running action can finish");
        if (now < startedAt) throw new IllegalArgumentException("finish time precedes action start");
        status = result;
        finishedAt = now;
        explanation = requireText(reason);
    }

    private static String requireText(String value) {
        Objects.requireNonNull(value, "reason");
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException("reason must not be blank");
        return normalized;
    }
}
