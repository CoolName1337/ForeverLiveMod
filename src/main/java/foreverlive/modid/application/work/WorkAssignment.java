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
        private final ResourceBundle requiredMaterials;
        private final ResourceBundle expectedOutput;
        private boolean materialsReleased;
        private boolean settled;
        private boolean refunded;

        public Escrow(ResourceStore issuerStore, ResourceStore workerStore, ResourceBundle reward) {
            this(issuerStore, workerStore, reward, ResourceBundle.empty(), ResourceBundle.empty());
        }

        public Escrow(ResourceStore issuerStore, ResourceStore workerStore,
                      ResourceBundle reward, ResourceBundle expectedOutput) {
            this(issuerStore, workerStore, reward, expectedOutput, ResourceBundle.empty());
        }

        public Escrow(ResourceStore issuerStore, ResourceStore workerStore,
                      ResourceBundle reward, ResourceBundle expectedOutput,
                      ResourceBundle requiredMaterials) {
            this(issuerStore, workerStore, reward, expectedOutput, requiredMaterials,
                    requiredMaterials.isEmpty());
        }

        public Escrow(ResourceStore issuerStore, ResourceStore workerStore,
                      ResourceBundle reward, ResourceBundle expectedOutput,
                      ResourceBundle requiredMaterials, boolean materialsAlreadyReleased) {
            this.issuerStore = Objects.requireNonNull(issuerStore, "issuerStore");
            this.workerStore = Objects.requireNonNull(workerStore, "workerStore");
            this.reward = Objects.requireNonNull(reward, "reward");
            this.expectedOutput = Objects.requireNonNull(expectedOutput, "expectedOutput");
            this.requiredMaterials = Objects.requireNonNull(requiredMaterials, "requiredMaterials");
            this.materialsReleased = requiredMaterials.isEmpty() || materialsAlreadyReleased;
        }

        /**
         * Return reserved inputs to the worker immediately before execution. This
         * keeps them unavailable while the contract is pending, but visible to the
         * action adapter that may need to consume them during actual work.
         */
        public void releaseMaterials() {
            if (materialsReleased) return;
            if (!workerStore.tryStore(requiredMaterials)) {
                throw new IllegalStateException("Worker inventory cannot receive its reserved input materials");
            }
            materialsReleased = true;
        }

        /**
         * Transfer verified deliverables to the issuer, then pay the worker.
         * If either inventory cannot complete the exchange, attempt a rollback and
         * leave the contract active so settlement can be retried.
         */
        public void settle() {
            if (refunded) throw new IllegalStateException("Escrow was already refunded");
            if (settled) return;

            boolean outputTransferred = false;
            if (!expectedOutput.isEmpty()) {
                if (!workerStore.tryConsume(expectedOutput)) {
                    throw new IllegalStateException("Worker does not hold the promised deliverables");
                }
                if (!issuerStore.tryStore(expectedOutput)) {
                    restoreOrThrow(workerStore, expectedOutput,
                            "Could not restore deliverables after issuer inventory rejected delivery");
                    throw new IllegalStateException("Issuer inventory cannot receive the promised deliverables yet");
                }
                outputTransferred = true;
            }

            if (!workerStore.tryStore(reward)) {
                if (outputTransferred) {
                    if (!issuerStore.tryConsume(expectedOutput)) {
                        throw new IllegalStateException("Could not roll back delivered goods after reward settlement failed");
                    }
                    restoreOrThrow(workerStore, expectedOutput,
                            "Could not restore worker deliverables after reward settlement failed");
                }
                throw new IllegalStateException("Worker inventory cannot receive the escrowed reward yet");
            }
            settled = true;
        }

        /** Return the unused reward to its owner when the contract fails or is cancelled. */
        public void refund() {
            if (settled) throw new IllegalStateException("A settled escrow cannot be refunded");
            if (refunded) return;
            if (!materialsReleased) {
                if (!workerStore.tryStore(requiredMaterials)) {
                    throw new IllegalStateException("Worker inventory cannot receive its returned input materials yet");
                }
                materialsReleased = true;
            }
            if (!issuerStore.tryStore(reward)) {
                throw new IllegalStateException("Issuer inventory cannot receive the refunded reward yet");
            }
            refunded = true;
        }

        public boolean isSettled() { return settled; }
        public boolean isRefunded() { return refunded; }
        public ResourceBundle reward() { return reward; }
        public ResourceBundle expectedOutput() { return expectedOutput; }
        public ResourceBundle requiredMaterials() { return requiredMaterials; }
        public boolean areMaterialsReleased() { return materialsReleased; }

        private static void restoreOrThrow(ResourceStore store, ResourceBundle goods, String message) {
            if (!goods.isEmpty() && !store.tryStore(goods)) throw new IllegalStateException(message);
        }
    }
}
