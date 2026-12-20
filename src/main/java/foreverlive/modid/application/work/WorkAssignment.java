package foreverlive.modid.application.work;

import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.economy.work.WorkContract;

import java.util.Objects;

/** One accepted work agreement paired with the action that will execute it. */
public record WorkAssignment(WorkContract contract, AgentAction action) {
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
}
