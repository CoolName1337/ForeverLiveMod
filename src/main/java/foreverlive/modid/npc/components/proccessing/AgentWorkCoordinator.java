package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.application.work.WorkAssignment;
import foreverlive.modid.application.work.WorkExecutionService;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.economy.resource.ResourceStore;
import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.domain.economy.work.WorkOfferEvaluator;
import foreverlive.modid.domain.observability.SimulationEventType;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.economy.WorkMarketSavedData;
import foreverlive.modid.npc.economy.WorkProjectSavedData;
import foreverlive.modid.npc.observability.ServerSimulationObservability;
import foreverlive.modid.npc.social.RelationshipGraphSavedData;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.UUID;

/**
 * Owns the NPC's market participation and contract settlement lifecycle.
 * Goal arbitration stays in NpcBrain; this coordinator only handles economic commitments.
 */
final class AgentWorkCoordinator {
    private final NpcEntity npc;
    private final NpcBrain brain;
    private long nextOfferCheckTick;
    private WorkAssignment activeAssignment;

    AgentWorkCoordinator(NpcEntity npc, NpcBrain brain) {
        this.npc = npc;
        this.brain = brain;
    }

    boolean hasActiveAssignment() {
        return activeAssignment != null;
    }

    boolean considerSpecificOffer(String rawOfferId) {
        if (!(npc.level() instanceof ServerLevel level)) return false;
        if (activeAssignment != null || (npc.hasRunningAction() && !npc.isIdleActionRunning())) return false;
        long now = level.getGameTime();
        WorkMarketSavedData marketData = WorkMarketSavedData.get(level);
        var board = marketData.board();
        foreverlive.modid.domain.economy.work.WorkOfferId offerId;
        try {
            offerId = new foreverlive.modid.domain.economy.work.WorkOfferId(UUID.fromString(rawOfferId));
        } catch (IllegalArgumentException invalidId) {
            return false;
        }
        if (!board.openOfferIds().contains(offerId)) return false;
        var offer = board.allOffers().stream().filter(candidate -> candidate.id().equals(offerId))
                .findFirst().orElse(null);
        if (offer == null || offer.issuerId().equals(npc.actorId())) return false;
        Optional<ResourceStore> issuerStore = findNpcStore(level, offer.issuerId());
        if (issuerStore.isEmpty()) return false;

        WorkExecutionService service = new WorkExecutionService(board, new WorkOfferEvaluator(),
                WorkProjectSavedData.get(level).board());
        boolean committed = board.contractsFor(npc.actorId()).stream().anyMatch(WorkContract::isActive);
        var evaluation = service.evaluate(npc.agentState(), offer, npc.resourceStore().snapshot(), committed);
        if (!evaluation.acceptable()) {
            ServerSimulationObservability.get(level).eventJournal().append(now, npc.actorId(),
                    SimulationEventType.DECISION_CHANGED, offer.title(),
                    "Player suggested offer; NPC declined: " + evaluation.explanation());
            return false;
        }
        if (npc.isIdleActionRunning()) {
            npc.stopActiveAction(now, "Yielding idle activity to a player-suggested offer under consideration");
        }
        var accepted = service.acceptBacked(npc.agentState(), offer, npc.resourceStore(), issuerStore.get(), now);
        if (accepted.isEmpty() || !service.start(accepted.get(), npc, now)) {
            restartIdleAction(now);
            return false;
        }
        activeAssignment = accepted.get();
        marketData.markChanged();
        recordWorkEvent(level, SimulationEventType.WORK_OFFER_ACCEPTED, accepted.get().contract(),
                "Accepted after player suggestion; NPC utility: " + evaluation.explanation());
        brain.setWorkGoal(brain.lastGoalScore(), now);
        return true;
    }

    /** Idle agents independently compare offers; no central assignment or forced profession exists. */
    boolean tryAcceptOrResumeWork(long now, float idleScore) {
        if (!(npc.level() instanceof ServerLevel level) || now < nextOfferCheckTick) return false;
        nextOfferCheckTick = now + 100L;

        WorkMarketSavedData market = WorkMarketSavedData.get(level);
        var board = market.board();
        WorkExecutionService service = new WorkExecutionService(
                board, new WorkOfferEvaluator(), WorkProjectSavedData.get(level).board());

        WorkContract existing = board.contractsFor(npc.actorId()).stream()
                .filter(contract -> contract.workerId().equals(npc.actorId()) && contract.isActive())
                .findFirst().orElse(null);
        if (existing != null) {
            Optional<ResourceStore> issuer = findNpcStore(level, existing.issuerId());
            if (issuer.isEmpty()) return false;
            WorkAssignment resumed = service.resume(existing, npc.resourceStore(), issuer.get()).orElseThrow();
            if (service.start(resumed, npc, now)) {
                activeAssignment = resumed;
                market.markChanged();
                recordWorkEvent(level, SimulationEventType.WORK_CONTRACT_RESUMED, existing,
                        "Resumed accepted work after world reload");
                brain.setWorkGoal(idleScore, now);
                return true;
            }
            market.markChanged();
            return false;
        }

        var openIdsBeforeExpiry = board.openOfferIds();
        var offers = board.openOffers(now);
        if (!openIdsBeforeExpiry.equals(board.openOfferIds())) market.markChanged();
        if (offers.isEmpty()) return false;
        var resources = npc.resourceStore().snapshot();
        boolean hasWorthwhileOffer = offers.stream().anyMatch(offer ->
                !offer.issuerId().equals(npc.actorId())
                        && service.evaluate(npc.agentState(), offer, resources, false).acceptable()
                        && findNpcStore(level, offer.issuerId()).isPresent());
        if (!hasWorthwhileOffer) return false;

        if (npc.isIdleActionRunning()) {
            npc.stopActiveAction(now, "Idle activity yielded to an independently accepted work offer");
        }
        var accepted = service.considerBestOffer(npc.agentState(), npc.resourceStore(),
                issuerId -> findNpcStore(level, issuerId), now);
        if (accepted.isEmpty()) {
            restartIdleAction(now);
            return false;
        }

        WorkAssignment assignment = accepted.get();
        if (!service.start(assignment, npc, now)) {
            market.markChanged();
            restartIdleAction(now);
            return false;
        }
        activeAssignment = assignment;
        market.markChanged();
        recordWorkEvent(level, SimulationEventType.WORK_OFFER_ACCEPTED, assignment.contract(),
                "Voluntarily accepted offer; reward escrowed: " + assignment.contract().offer().reward()
                        + "; expected output: " + assignment.contract().offer().expectedOutput());
        brain.setWorkGoal(idleScore, now);
        return true;
    }

    void settleFinishedWork(long now) {
        WorkAssignment assignment = activeAssignment;
        if (assignment == null || !(npc.level() instanceof ServerLevel level)) return;
        WorkMarketSavedData market = WorkMarketSavedData.get(level);
        NpcEntity issuerEntity = findNpcEntity(level, assignment.contract().issuerId());
        if (issuerEntity == null) return;

        if (assignment.action().status() == AgentAction.Status.COMPLETED
                && !assignment.contract().offer().expectedOutput().isEmpty()
                && npc.distanceToSqr(issuerEntity) > 9.0) {
            AgentAction transport = new AgentAction(npc.actorId(), ActionType.TRANSPORT,
                    assignment.contract().id());
            if (npc.startAction(transport, now, "Carry contracted output to " + issuerEntity.getNpcName())) {
                activeAssignment = new WorkAssignment(assignment.contract(), transport, assignment.escrow());
                brain.setWorkGoal(brain.lastGoalScore(), now);
            } else {
                nextOfferCheckTick = now + 20L;
            }
            return;
        }

        WorkExecutionService service = new WorkExecutionService(market.board(), new WorkOfferEvaluator(),
                WorkProjectSavedData.get(level).board());
        try {
            switch (assignment.action().status()) {
                case RUNNING, REQUESTED -> { return; }
                case COMPLETED -> {
                    service.complete(assignment, now, assignment.action().explanation(),
                            event -> RelationshipGraphSavedData.get(level.getServer()).record(event));
                    WorkProjectSavedData.get(level).markChanged();
                    recordWorkEvent(level, SimulationEventType.WORK_CONTRACT_COMPLETED, assignment.contract(),
                            assignment.action().explanation());
                }
                case FAILED -> {
                    service.fail(assignment, now, assignment.action().explanation());
                    recordWorkEvent(level, SimulationEventType.WORK_CONTRACT_FAILED, assignment.contract(),
                            assignment.action().explanation());
                }
                case CANCELLED -> {
                    service.cancel(assignment, now, assignment.action().explanation());
                    recordWorkEvent(level, SimulationEventType.WORK_CONTRACT_CANCELLED, assignment.contract(),
                            assignment.action().explanation());
                }
            }
            market.markChanged();
            activeAssignment = null;
            brain.setActiveGoal(NeedType.IDLE, 5.0f, now);
        } catch (IllegalStateException settlementPending) {
            nextOfferCheckTick = now + 20L;
        }
    }

    private NpcEntity findNpcEntity(ServerLevel level, foreverlive.modid.domain.shared.ActorId actorId) {
        for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
            if (entity instanceof NpcEntity other && other.isAlive() && other.actorId().equals(actorId)) return other;
        }
        return null;
    }

    private Optional<ResourceStore> findNpcStore(ServerLevel level,
                                                  foreverlive.modid.domain.shared.ActorId actorId) {
        NpcEntity entity = findNpcEntity(level, actorId);
        return entity == null ? Optional.empty() : Optional.of(entity.resourceStore());
    }

    private void recordWorkEvent(ServerLevel level, SimulationEventType type,
                                 WorkContract contract, String summary) {
        ServerSimulationObservability.get(level).eventJournal().append(
                level.getGameTime(), npc.actorId(), type, contract.offer().title(),
                summary + " [contract=" + contract.id() + ", issuer=" + contract.issuerId() + "]");
    }

    private void restartIdleAction(long now) {
        if (!npc.hasRunningAction()) {
            AgentAction idle = new AgentAction(npc.actorId(), ActionType.IDLE, null);
            if (npc.startAction(idle, now, "Remain available while no worthwhile work offer is accepted")) {
                brain.setActiveGoal(NeedType.IDLE, 5.0f, now);
            }
        }
    }
}
