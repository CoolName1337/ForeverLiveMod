package foreverlive.modid.application.work;

import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceStore;
import foreverlive.modid.domain.economy.work.WorkContract;

import java.util.Objects;

/**
 * One accepted work agreement paired with its executable action and (when accepted
 * through the backed path) the resources held in escrow for settlement.
 */
public record WorkAssignment(WorkContract contract, AgentAction action, Escrow escrow) {
    public WorkAssignment(WorkContract contract, AgentAction action) {
        this(contract, action, null);
    }

    public WorkAssignment {
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(action, "action");
        if (!contract.id().equals(action.contractId())) {
            throw new IllegalArgumentException("Action must reference its work contract");
        }
        if (!contract.workerId().equals(action.actorId())) {
            throw new IllegalArgumentException("Action actor must be the contracted worker");
        }
    }

    /** Runtime settlement state. ResourceStore implementations remain platform adapters. */
    public static final class Escrow {
        private final ResourceStore issuerStore;
        private final ResourceStore workerStore;
        private final ResourceBundle reward;
        private boolean settled;
        private boolean refunded;

        public Escrow(ResourceStore issuerStore, ResourceStore workerStore, ResourceBundle reward) {
            this.issuerStore = Objects.requireNonNull(issuerStore, "issuerStore");
            this.workerStore = Objects.requireNonNull(workerStore, "workerStore");
            this.reward = Objects.requireNonNull(reward, "reward");
        }

        /** Deliver the promised reward exactly once, only after verified action completion. */
        public void settle() {
            if (refunded) throw new IllegalStateException("Escrow was already refunded");
            if (settled) return;
            if (!workerStore.tryStore(reward)) {
                throw new IllegalStateException("Worker inventory cannot receive the escrowed reward yet");
            }
            settled = true;
        }

        /** Return the unused reward to its owner when the contract fails or is cancelled. */
        public void refund() {
            if (settled) throw new IllegalStateException("A settled escrow cannot be refunded");
            if (refunded) return;
            if (!issuerStore.tryStore(reward)) {
                throw new IllegalStateException("Issuer inventory cannot receive the refunded reward yet");
            }
            refunded = true;
        }

        public boolean isSettled() { return settled; }
        public boolean isRefunded() { return refunded; }
        public ResourceBundle reward() { return reward; }
    }
}
