package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;

/** Accepted agreement. Only the assigned worker may complete or fail it. */
public final class WorkContract {
    public enum Status { ACTIVE, COMPLETED, FAILED, CANCELLED }

    private final WorkContractId id;
    private final WorkOffer offer;
    private final ActorId workerId;
    private final long acceptedAt;
    private Status status = Status.ACTIVE;
    private long finishedAt = -1L;
    private String outcome = "";
    private boolean materialsReleased;

    WorkContract(WorkContractId id, WorkOffer offer, ActorId workerId, long acceptedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.offer = Objects.requireNonNull(offer, "offer");
        this.workerId = Objects.requireNonNull(workerId, "workerId");
        if (acceptedAt < offer.createdAt() || acceptedAt >= offer.expiresAt()) {
            throw new IllegalArgumentException("Contract acceptance is outside the offer lifetime");
        }
        if (offer.issuerId().equals(workerId)) {
            throw new IllegalArgumentException("An issuer cannot accept their own offer");
        }
        this.acceptedAt = acceptedAt;
    }

    /** Rehydrates persisted agreement state without replaying acceptance side effects. */
    public static WorkContract restore(
            WorkContractId id, WorkOffer offer, ActorId workerId, long acceptedAt,
            Status status, long finishedAt, String outcome
    ) {
        return restore(id, offer, workerId, acceptedAt, status, finishedAt, outcome, false);
    }

    public static WorkContract restore(
            WorkContractId id, WorkOffer offer, ActorId workerId, long acceptedAt,
            Status status, long finishedAt, String outcome, boolean materialsReleased
    ) {
        WorkContract contract = new WorkContract(id, offer, workerId, acceptedAt);
        contract.status = Objects.requireNonNull(status, "status");
        contract.finishedAt = finishedAt;
        contract.outcome = Objects.requireNonNull(outcome, "outcome");
        contract.materialsReleased = materialsReleased;
        if (status == Status.ACTIVE && finishedAt != -1L) {
            throw new IllegalArgumentException("Active contract cannot have a finish time");
        }
        if (status != Status.ACTIVE && (finishedAt < acceptedAt || outcome.isBlank())) {
            throw new IllegalArgumentException("Finished contract has invalid persisted state");
        }
        return contract;
    }

    public WorkContractId id() { return id; }
    public WorkOffer offer() { return offer; }
    public ActorId issuerId() { return offer.issuerId(); }
    public ActorId workerId() { return workerId; }
    public long acceptedAt() { return acceptedAt; }
    public Status status() { return status; }
    public long finishedAt() { return finishedAt; }
    public String outcome() { return outcome; }
    public boolean materialsReleased() { return materialsReleased; }

    /** Records that the reserved inputs were released to the worker's executor. */
    public void markMaterialsReleased(ActorId worker) {
        if (!workerId.equals(Objects.requireNonNull(worker, "worker"))) {
            throw new IllegalArgumentException("Only the assigned worker may release contract materials");
        }
        if (status != Status.ACTIVE) throw new IllegalStateException("Contract is no longer active");
        materialsReleased = true;
    }

    public boolean isActive() { return status == Status.ACTIVE; }

    public void complete(ActorId worker, long now) {
        complete(worker, now, "Work completed");
    }

    public void complete(ActorId worker, long now, String outcome) {
        finish(worker, now, Status.COMPLETED, requireText(outcome));
    }

    public void fail(ActorId worker, long now, String reason) {
        finish(worker, now, Status.FAILED, requireText(reason));
    }

    public void cancelByIssuer(ActorId issuer, long now, String reason) {
        if (!issuerId().equals(Objects.requireNonNull(issuer, "issuer"))) {
            throw new IllegalArgumentException("Only the issuer may cancel this contract");
        }
        finishActive(now, Status.CANCELLED, requireText(reason));
    }

    private void finish(ActorId worker, long now, Status result, String message) {
        if (!workerId.equals(Objects.requireNonNull(worker, "worker"))) {
            throw new IllegalArgumentException("Only the assigned worker may finish this contract");
        }
        finishActive(now, result, message);
    }

    private void finishActive(long now, Status result, String message) {
        if (status != Status.ACTIVE) throw new IllegalStateException("Contract is no longer active");
        if (now < acceptedAt) throw new IllegalArgumentException("Finish time precedes acceptance");
        status = result;
        finishedAt = now;
        outcome = message;
    }

    private static String requireText(String value) {
        Objects.requireNonNull(value, "reason");
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException("reason must not be blank");
        return normalized;
    }
}
