package foreverlive.modid.application.work;

import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.application.action.AgentActionRuntime;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.economy.resource.ResourceStore;
import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.domain.economy.work.WorkOffer;
import foreverlive.modid.domain.economy.work.WorkOfferBoard;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluation;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluator;
import foreverlive.modid.domain.economy.work.WorkProject;
import foreverlive.modid.domain.economy.work.WorkProjectBoard;
import foreverlive.modid.domain.social.RelationshipGraph;
import foreverlive.modid.domain.social.SocialInteractionEvent;
import foreverlive.modid.domain.social.SocialInteractionPolicy;

import java.util.Objects;
import java.util.Optional;
import java.util.Comparator;
import java.util.function.Function;
import java.util.function.Consumer;

/** Coordinates voluntary offer acceptance, resource-backed contracts, actions, and social evidence. */
public final class WorkExecutionService {
    private final WorkOfferBoard board;
    private final WorkOfferEvaluator evaluator;
    private final WorkProjectBoard projects;

    public WorkExecutionService(WorkOfferBoard board, WorkOfferEvaluator evaluator) {
        this(board, evaluator, null);
    }

    public WorkExecutionService(WorkOfferBoard board, WorkOfferEvaluator evaluator, WorkProjectBoard projects) {
        this.board = Objects.requireNonNull(board, "board");
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
        this.projects = projects;
    }

    public WorkOfferEvaluation evaluate(
            AgentState agent, WorkOffer offer, ResourceSnapshot resources, boolean hasActiveContract) {
        return evaluator.evaluate(agent, offer, resources, hasActiveContract);
    }

    /**
     * Lightweight domain-only acceptance retained for pure policy tests and simulations.
     * Game adapters should use {@link #acceptBacked} so materials and payment are reserved.
     */
    public Optional<WorkAssignment> accept(
            AgentState agent, WorkOffer offer, ResourceSnapshot resources, long now) {
        Objects.requireNonNull(agent, "agent");
        Objects.requireNonNull(offer, "offer");
        boolean committed = board.contractsFor(agent.id()).stream().anyMatch(WorkContract::isActive);
        if (!evaluator.evaluate(agent, offer, resources, committed).acceptable()) return Optional.empty();

        Optional<WorkContract> accepted = board.tryAccept(offer.id(), agent.id(), now);
        return accepted.map(contract -> assignment(contract));
    }

    /**
     * Let this agent independently inspect the market and accept its highest-utility
     * affordable offer. Issuer lookup is an adapter concern; no caller assigns a job.
     */
    public Optional<WorkAssignment> considerBestOffer(
            AgentState agent,
            ResourceStore workerStore,
            Function<foreverlive.modid.domain.shared.ActorId, Optional<ResourceStore>> issuerStores,
            long now
    ) {
        Objects.requireNonNull(agent, "agent");
        Objects.requireNonNull(workerStore, "workerStore");
        Objects.requireNonNull(issuerStores, "issuerStores");
        if (board.contractsFor(agent.id()).stream().anyMatch(WorkContract::isActive)) return Optional.empty();

        ResourceSnapshot resources = workerStore.snapshot();
        return board.openOffers(now).stream()
                .filter(offer -> !offer.issuerId().equals(agent.id()))
                .map(offer -> new java.util.AbstractMap.SimpleImmutableEntry<>(
                        offer, evaluator.evaluate(agent, offer, resources, false)))
                .filter(entry -> entry.getValue().acceptable())
                .sorted(Comparator
                        .<java.util.Map.Entry<WorkOffer, WorkOfferEvaluation>>comparingDouble(
                                entry -> entry.getValue().score()).reversed()
                        .thenComparingLong(entry -> entry.getKey().createdAt())
                        .thenComparing(entry -> entry.getKey().id().value().toString()))
                .map(entry -> issuerStores.apply(entry.getKey().issuerId())
                        .flatMap(store -> acceptBacked(agent, entry.getKey(), workerStore, store, now)))
                .filter(Optional::isPresent)
                .map(Optional::orElseThrow)
                .findFirst();
    }

    /**
     * Accepts an offer only after the worker's input materials and issuer's promised
     * reward have been physically reserved. The reservation is rolled back if the
     * contract cannot be created. This is the required path for in-world trading.
     */
    public Optional<WorkAssignment> acceptBacked(
            AgentState agent,
            WorkOffer offer,
            ResourceStore workerStore,
            ResourceStore issuerStore,
            long now
    ) {
        Objects.requireNonNull(agent, "agent");
        Objects.requireNonNull(offer, "offer");
        Objects.requireNonNull(workerStore, "workerStore");
        Objects.requireNonNull(issuerStore, "issuerStore");

        if (offer.projectId() != null
                && (projects == null || projects.find(offer.projectId()).filter(
                        project -> project.status() == WorkProject.Status.OPEN).isEmpty())) {
            return Optional.empty();
        }

        boolean committed = board.contractsFor(agent.id()).stream().anyMatch(WorkContract::isActive);
        ResourceSnapshot workerSnapshot = workerStore.snapshot();
        if (!evaluator.evaluate(agent, offer, workerSnapshot, committed).acceptable()) return Optional.empty();

        if (!workerStore.tryConsume(offer.requiredMaterials())) return Optional.empty();
        if (!issuerStore.tryConsume(offer.reward())) {
            restoreOrThrow(workerStore, offer.requiredMaterials(),
                    "Worker materials could not be restored after issuer failed to fund the offer");
            return Optional.empty();
        }

        Optional<WorkContract> accepted;
        try {
            accepted = board.tryAccept(offer.id(), agent.id(), now);
        } catch (RuntimeException exception) {
            rollbackReservations(workerStore, issuerStore, offer);
            throw exception;
        }
        if (accepted.isEmpty()) {
            rollbackReservations(workerStore, issuerStore, offer);
            return Optional.empty();
        }

        WorkContract contract = accepted.get();
        return Optional.of(new WorkAssignment(contract, createAction(contract),
                new WorkAssignment.Escrow(issuerStore, workerStore, offer.reward(), offer.expectedOutput(), offer.requiredMaterials())));
    }

    /**
     * Rebuilds the runtime wrapper for a persisted active contract after world reload.
     * The offer's materials and reward were already removed from their physical stores
     * when the contract was accepted, so the escrow resumes in the reserved state.
     */
    public Optional<WorkAssignment> resume(
            WorkContract contract, ResourceStore workerStore, ResourceStore issuerStore
    ) {
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(workerStore, "workerStore");
        Objects.requireNonNull(issuerStore, "issuerStore");
        if (!contract.isActive()) return Optional.empty();
        if (!board.findContract(contract.id()).filter(stored -> stored == contract).isPresent()) {
            throw new IllegalArgumentException("Contract does not belong to this work board");
        }
        return Optional.of(new WorkAssignment(contract, createAction(contract),
                new WorkAssignment.Escrow(issuerStore, workerStore, contract.offer().reward(),
                        contract.offer().expectedOutput(), contract.offer().requiredMaterials(),
                        contract.materialsReleased())));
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
            if (assignment.escrow() != null) {
                try {
                    assignment.escrow().releaseMaterials();
                } catch (IllegalStateException inventoryFull) {
                    // Keep the funded contract active. The worker may retry when
                    // personal inventory space becomes available.
                    return false;
                }
                assignment.contract().markMaterialsReleased(assignment.contract().workerId());
            }
            boolean started = runtime.start(assignment.action(), now,
                    "Executing accepted work offer: " + assignment.contract().offer().title());
            if (!started && assignment.contract().isActive()) {
                if (assignment.action().status() == AgentAction.Status.REQUESTED) {
                    assignment.action().reject(now, "No compatible action executor is available");
                }
                if (assignment.action().status() == AgentAction.Status.FAILED) {
                    failContractAndRefund(assignment, now, assignment.action().explanation());
                }
            }
            return started;
        } catch (RuntimeException exception) {
            if (assignment.contract().isActive()) {
                if (assignment.action().status() == AgentAction.Status.REQUESTED) {
                    assignment.action().reject(now, "Action executor failed before accepting the action");
                }
                if (assignment.action().status() == AgentAction.Status.FAILED) {
                    failContractAndRefund(assignment, now, assignment.action().explanation());
                }
            }
            throw exception;
        }
    }

    /** Complete only after the executor confirms that the promised result actually occurred. */
    public void complete(WorkAssignment assignment, long now, String outcome, RelationshipGraph relationships) {
        Objects.requireNonNull(relationships, "relationships");
        complete(assignment, now, outcome,
                event -> SocialInteractionPolicy.apply(event, relationships));
    }

    /** Completion variant allowing the platform adapter to persist social evidence atomically. */
    public void complete(WorkAssignment assignment, long now, String outcome,
                         Consumer<SocialInteractionEvent> socialRecorder) {
        Objects.requireNonNull(assignment, "assignment");
        Objects.requireNonNull(socialRecorder, "socialRecorder");
        WorkContract contract = assignment.contract();
        AgentAction action = assignment.action();
        if (!contract.isActive()) throw new IllegalStateException("Work contract is no longer active");
        if (action.status() != AgentAction.Status.COMPLETED) {
            throw new IllegalStateException("Work action must be completed by its executor before contract completion");
        }
        WorkProject project = null;
        if (contract.offer().projectId() != null) {
            if (projects == null) throw new IllegalStateException("A project-linked offer requires a project board");
            project = projects.find(contract.offer().projectId())
                    .orElseThrow(() -> new IllegalStateException("The linked work project no longer exists"));
            if (project.status() != WorkProject.Status.OPEN) {
                throw new IllegalStateException("The linked work project is not open");
            }
            if (assignment.escrow() == null || assignment.escrow().expectedOutput().isEmpty()) {
                throw new IllegalStateException("Project progress requires escrowed, verifiable deliverables");
            }
        }
        // If either inventory has no room, keep the contract active and retry settlement later.
        if (assignment.escrow() != null) assignment.escrow().settle();
        if (project != null) {
            project.recordDelivery(contract.workerId(), assignment.escrow().expectedOutput(), now);
            if (project.status() == WorkProject.Status.COMPLETED) {
                board.withdrawProjectOffers(project.id(), project.founderId());
            }
        }
        contract.complete(action.actorId(), now, outcome);
        socialRecorder.accept(new SocialInteractionEvent(
                contract.issuerId(), contract.workerId(), SocialInteractionEvent.Kind.COOPERATED, now));
    }

    public void fail(WorkAssignment assignment, long now, String reason) {
        Objects.requireNonNull(assignment, "assignment");
        WorkContract contract = assignment.contract();
        AgentAction action = assignment.action();
        if (!contract.isActive()) throw new IllegalStateException("Work contract is no longer active");
        if (action.status() != AgentAction.Status.FAILED) {
            throw new IllegalStateException("Work action must report failure before the contract is failed");
        }
        failContractAndRefund(assignment, now, reason);
    }

    /** Refunds a contract whose running action was cancelled by its worker or safety logic. */
    public void cancel(WorkAssignment assignment, long now, String reason) {
        Objects.requireNonNull(assignment, "assignment");
        if (!assignment.contract().isActive()) throw new IllegalStateException("Work contract is no longer active");
        if (assignment.action().status() != AgentAction.Status.CANCELLED) {
            throw new IllegalStateException("Work action must be cancelled before its contract is abandoned");
        }
        failContractAndRefund(assignment, now, reason);
    }

    private static WorkAssignment assignment(WorkContract contract) {
        return new WorkAssignment(contract, createAction(contract));
    }

    private static AgentAction createAction(WorkContract contract) {
        // taskType is the stable ActionType id (for example, action_woodcut).
        return new AgentAction(contract.workerId(),
                new ActionType(contract.offer().taskType()), contract.id());
    }

    private static void failContractAndRefund(WorkAssignment assignment, long now, String reason) {
        if (assignment.escrow() != null) assignment.escrow().refund();
        assignment.contract().fail(assignment.action().actorId(), now, reason);
    }

    private static void rollbackReservations(ResourceStore worker, ResourceStore issuer, WorkOffer offer) {
        restoreOrThrow(issuer, offer.reward(), "Could not roll back an offer reward reservation");
        restoreOrThrow(worker, offer.requiredMaterials(), "Could not roll back worker material reservation");
    }

    private static void restoreOrThrow(ResourceStore store,
                                       foreverlive.modid.domain.economy.resource.ResourceBundle goods,
                                       String message) {
        if (!goods.isEmpty() && !store.tryStore(goods)) throw new IllegalStateException(message);
    }
}
