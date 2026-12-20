package foreverlive.modid.npc.production;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;

import java.util.Objects;

/** Minecraft executor that binds a WOODCUT domain action to vanilla navigation and world drops. */
public final class WoodcuttingActionPort implements AgentActionPort {
    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private AgentAction activeAction;

    public WoodcuttingActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null
                && ActionType.WOODCUT.equals(action.type())
                && npc.actorId().equals(action.actorId())
                && activeAction == null
                && !npc.isWoodcuttingActive()
                && !npc.level().isClientSide();
    }

    @Override
    public void start(AgentAction action) {
        if (!canStart(action)) throw new IllegalStateException("NPC cannot start this woodcutting action");
        activeAction = action;
        npc.startWoodcutting(
                () -> {
                    if (activeAction == action && action.status() == AgentAction.Status.RUNNING) {
                        activeAction = null;
                        dispatcher.complete(action, npc.level().getGameTime(), "A log was harvested into the NPC world inventory");
                    }
                },
                reason -> {
                    if (activeAction == action && action.status() == AgentAction.Status.RUNNING) {
                        activeAction = null;
                        dispatcher.fail(action, npc.level().getGameTime(), reason);
                    }
                });
    }

    /** Called by the owning NPC after its process tick. */
    public void tickActive(long now) {
        if (activeAction != null && activeAction.status() == AgentAction.Status.RUNNING) {
            dispatcher.tick(activeAction, now);
        }
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction == action && !npc.isWoodcuttingActive()) {
            activeAction = null;
            dispatcher.fail(action, npc.level().getGameTime(), "Woodcutting process stopped before reporting completion");
        }
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction == action) {
            activeAction = null;
            npc.stopWoodcutting();
        }
    }

    private boolean canStart(AgentAction action) {
        return action != null && ActionType.WOODCUT.equals(action.type())
                && npc.actorId().equals(action.actorId())
                && activeAction == null && !npc.isWoodcuttingActive()
                && !npc.level().isClientSide();
    }
}
