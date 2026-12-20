package foreverlive.modid.application.work;

import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.domain.economy.work.WorkOffer;
import foreverlive.modid.domain.economy.work.WorkOfferBoard;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluation;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluator;
import foreverlive.modid.domain.economy.work.WorkOfferId;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.RelationshipGraph;
import foreverlive.modid.domain.social.SocialInteractionEvent;
import foreverlive.modid.domain.social.SocialInteractionPolicy;

import java.util.Objects;
import java.util.Optional;

/**
 * Coordinates voluntary offer acceptance, contract creation, action execution,
 * and the social evidence produced by an actual completed agreement.
 */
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

    /** Returns empty when the agent declines, lacks resources, or the offer is no longer available. */
    public Optional<WorkAssignment> accept(
            AgentState agent, WorkOffer offer, ResourceSnapshot resources, long now) {
        Objects.requireNonNull(agent, "agent");
        Objects.requireNonNull(offer, "offer");
        WorkOfferEvaluation evaluation = evaluator.evaluate(agent, offer, resources,
                board.contractsFor(agent.id()).stream().anyMatch(WorkContract::isActive));
        if (!evaluation.acceptable()) return Optional.empty();

        Optional<WorkContract> accepted = board.tryAccept(offer.id(), agent.id(), now);
        if (accepted.isEmpty()) return Optional.empty();

        WorkContract contract = accepted.get();
        AgentAction action = new AgentAction(agent.id(), new ActionType(offer.taskType()), contract.id());
        return Optional.of(new WorkAssignment(contract, action));
    }

    /** Completion is recorded only after the platform adapter confirms the real-world result. */
    public void complete(WorkAssignment assignment, long now, String outcome, RelationshipGraph relationships) {
        Objects.requireNonNull(assignment, "assignment");
        Objects.requireNonNull(relationships, "relationships");
        WorkContract contract = assignment.contract();
        contract.complete(assignment.action().actorId(), now);
        assignment.action().complete(now, outcome);
        SocialInteractionPolicy.apply(new SocialInteractionEvent(
                contract.issuerId(), contract.workerId(), SocialInteractionEvent.Kind.COOPERATED, now),
                relationships);
    }

    public void fail(WorkAssignment assignment, long now, String reason) {
        Objects.requireNonNull(assignment, "assignment");
        WorkContract contract = assignment.contract();
        contract.fail(assignment.action().actorId(), now, reason);
        if (assignment.action().status() == AgentAction.Status.RUNNING) {
            assignment.action().fail(now, reason);
        }
    }
}
