package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.economy.WorkMarketSavedData;
import net.minecraft.server.level.ServerLevel;

import java.util.Objects;

/** Physically carries contract deliverables to the issuer before economic settlement. */
public final class TransportActionPort implements AgentActionPort {
    private static final double ARRIVAL_DISTANCE_SQUARED = 9.0;
    private static final long TIMEOUT_TICKS = 1_200L;
    private static final int MAX_REPLANS = 4;

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private AgentAction activeAction;
    private NpcEntity issuer;
    private long startedAt;
    private int replans;

    public TransportActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && ActionType.TRANSPORT.equals(action.type())
                && action.contractId() != null && npc.actorId().equals(action.actorId())
                && npc.isAlive() && !npc.level().isClientSide() && activeAction == null
                && resolveIssuer(action) != null;
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("No loaded issuer is available for this delivery");
        activeAction = action;
        issuer = resolveIssuer(action);
        startedAt = npc.level().getGameTime();
        replans = 0;
        if (npc.distanceToSqr(issuer) <= ARRIVAL_DISTANCE_SQUARED) {
            dispatcher.complete(action, startedAt, "Already within delivery distance of the work issuer");
            clear();
            return;
        }
        if (!npc.getNavigation().moveTo(issuer, 1.05)) {
            clear();
            throw new IllegalStateException("Minecraft navigation could not begin the delivery route");
        }
        action.updateExplanation("Transporting contracted goods to " + issuer.getNpcName()
                + " at " + issuer.blockPosition());
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        long now = npc.level().getGameTime();
        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "Courier is no longer alive");
            return;
        }
        if (now - startedAt >= TIMEOUT_TICKS) {
            dispatcher.fail(action, now, "Delivery route exceeded its time budget");
            return;
        }
        if (issuer == null || !issuer.isAlive() || issuer.level() != npc.level()) {
            dispatcher.fail(action, now, "Work issuer became unavailable during delivery");
            return;
        }
        npc.getLookControl().setLookAt(issuer, 10.0f, 10.0f);
        double distance = npc.distanceToSqr(issuer);
        if (distance <= ARRIVAL_DISTANCE_SQUARED) {
            npc.getNavigation().stop();
            dispatcher.complete(action, now, "Reached the work issuer; contracted goods are ready for handover");
            clear();
            return;
        }
        if (npc.getNavigation().isDone()) {
            if (replans++ >= MAX_REPLANS || !npc.getNavigation().moveTo(issuer, 1.05)) {
                dispatcher.fail(action, now, "Courier could not reach the work issuer");
                return;
            }
            action.updateExplanation("Replanning delivery route; squared distance " + distance);
        }
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction != action) return;
        npc.getNavigation().stop();
        clear();
    }

    private NpcEntity resolveIssuer(AgentAction action) {
        if (!(npc.level() instanceof ServerLevel serverLevel) || action.contractId() == null) return null;
        WorkContract contract = WorkMarketSavedData.get(serverLevel).board()
                .findContract(action.contractId()).filter(WorkContract::isActive).orElse(null);
        if (contract == null) return null;
        for (net.minecraft.world.entity.Entity entity : serverLevel.getAllEntities()) {
            if (entity instanceof NpcEntity candidate && candidate.isAlive()
                    && candidate.actorId().equals(contract.issuerId())) return candidate;
        }
        return null;
    }

    private void clear() {
        activeAction = null;
        issuer = null;
        replans = 0;
    }
}
