package foreverlive.modid.application.work;

import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.application.action.AgentActionRuntime;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.domain.economy.work.WorkOffer;
import foreverlive.modid.domain.economy.work.WorkOfferBoard;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluation;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluator;
import foreverlive.modid.domain.social.RelationshipGraph;
import foreverlive.modid.domain.social.SocialInteractionEvent;
import foreverlive.modid.domain.social.SocialInteractionPolicy;

import java.util.Objects;
import java.util.Optional;

/** Coordinates voluntary offer acceptance, contracts, executable actions, and social evidence. */
public final class WorkExecutionService {
    private final WorkOfferBoard board;
    private final WorkOfferEvaluator evaluator;

    public WorkExecutionService(WorkOfferBoard board, WorkOfferEvaluator evaluator) {
        this.board = Objects.requireNonNull(board, "board");
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
    }

    public WorkOfferEvaluation evaluate(
            AgentState agent, WorkOffer offer, ResourceSnapshot resources, boolean hasActiveContract) {
        return evaluator.evaluate(agent, offer, resources, hasActiveContract);
    }

    /** Empty means the agent declined, lacked materials, or the offer was already claimed/expired. */
    public Optional<WorkAssignment> accept(
            AgentState agent, WorkOffer offer, ResourceSnapshot resources, long now) {
        Objects.requireNonNull(agent, "agent");
        Objects.requireNonNull(offer, "offer");
        boolean committed = board.contractsFor(agent.id()).stream().anyMatch(WorkContract::isActive);
        if (!evaluator.evaluate(agent, offer, resources, committed).acceptable()) return Optional.empty();

        Optional<WorkContract> accepted = board.tryAccept(offer.id(), agent.id(), now);
        if (accepted.isEmpty()) return Optional.empty();

        WorkContract contract = accepted.get();
        // taskType is the stable ActionType id (for example, action_woodcut).
        AgentAction action = new AgentAction(agent.id(), new ActionType(offer.taskType()), contract.id());
        return Optional.of(new WorkAssignment(contract, action));
    }

    /** Starts the accepted contract through the executor registered for its ActionType. */
    public boolean start(WorkAssignment assignment, AgentActionRuntime runtime, long now) {
        Objects.requireNonNull(assignment, "assignment");
        Objects.requireNonNull(runtime, "runtime");
        if (!assignment.contract().isActive()) {
            throw new IllegalStateException("Cannot start work for an inactive contract");
        }
        if (assignment.action().status() != AgentAction.Status.REQUESTED) {
            throw new IllegalStateException("Work action is not awaiting execution");
        }
        try {
            boolean started = runtime.start(assignment.action(), now,
                    "Executing accepted work offer: " + assignment.contract().offer().title());
            if (!started && assignment.contract().isActive()) {
                if (assignment.action().status() == AgentAction.Status.REQUESTED) {
                    assignment.action().reject(now, "No compatible action executor is available");
                }
                if (assignment.action().status() == AgentAction.Status.FAILED) {
                    assignment.contract().fail(assignment.action().actorId(), now,
                            assignment.action().explanation());
                }
            }
            return started;
        } catch (RuntimeException exception) {
            if (assignment.contract().isActive()) {
                if (assignment.action().status() == AgentAction.Status.REQUESTED) {
                    assignment.action().reject(now, "Action executor failed before accepting the action");
                }
                if (assignment.action().status() == AgentAction.Status.FAILED) {
                    assignment.contract().fail(assignment.action().actorId(), now,
                            assignment.action().explanation());
                }
            }
            throw exception;
        }
    }

    /** Complete only after the executor confirms that the promised result actually occurred. */
    public void complete(WorkAssignment assignment, long now, String outcome, RelationshipGraph relationships) {
        Objects.requireNonNull(assignment, "assignment");
        Objects.requireNonNull(relationships, "relationships");
        WorkContract contract = assignment.contract();
        AgentAction action = assignment.action();
        if (!contract.isActive()) throw new IllegalStateException("Work contract is no longer active");
        if (action.status() != AgentAction.Status.COMPLETED) {
            throw new IllegalStateException("Work action must be completed by its executor before contract completion");
        }
        contract.complete(action.actorId(), now, outcome);
        // The issuer is the observer: the worker's fulfilled promise becomes social evidence.
        SocialInteractionPolicy.apply(new SocialInteractionEvent(
                contract.issuerId(), contract.workerId(), SocialInteractionEvent.Kind.COOPERATED, now),
                relationships);
    }

    public void fail(WorkAssignment assignment, long now, String reason) {
        Objects.requireNonNull(assignment, "assignment");
        WorkContract contract = assignment.contract();
        AgentAction action = assignment.action();
        if (!contract.isActive()) throw new IllegalStateException("Work contract is no longer active");
        if (action.status() != AgentAction.Status.FAILED) {
            throw new IllegalStateException("Work action must report failure before the contract is failed");
        }
        contract.fail(action.actorId(), now, reason);
    }
}
