package foreverlive.modid.npc.production;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.npc.economy.WorkMarketSavedData;
import net.minecraft.server.level.ServerLevel;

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
                && npc.isAlive()
                && activeAction == null
                && !npc.isWoodcuttingActive()
                && !npc.level().isClientSide();
    }

    @Override
    public void start(AgentAction action) {
        if (!canStart(action)) throw new IllegalStateException("NPC cannot start this woodcutting action");
        activeAction = action;
        ResourceBundle expectedOutput = expectedOutputFor(action);
        npc.startWoodcutting(action,
                () -> {
                    if (activeAction == action && action.status() == AgentAction.Status.RUNNING) {
                        if (!npc.collectWorkOutput(action, expectedOutput)) {
                            activeAction = null;
                            dispatcher.fail(action, npc.level().getGameTime(),
                                    "Harvested block did not produce the exact contracted deliverables");
                            return;
                        }
                        activeAction = null;
                        dispatcher.complete(action, npc.level().getGameTime(),
                                "A log was harvested and contracted deliverables were collected into personal inventory");
                    }
                },
                reason -> {
                    if (activeAction == action && action.status() == AgentAction.Status.RUNNING) {
                        activeAction = null;
                        dispatcher.fail(action, npc.level().getGameTime(), reason);
                    }
                }, expectedOutput);
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        npc.tickWoodcuttingProcess(action);
        if (activeAction == action && !npc.isWoodcuttingActive()) {
            activeAction = null;
            dispatcher.fail(action, npc.level().getGameTime(), "Woodcutting process stopped before reporting completion");
        }
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction == action) {
            activeAction = null;
            npc.stopWoodcutting(action);
        }
    }

    private ResourceBundle expectedOutputFor(AgentAction action) {
        if (action.contractId() == null || !(npc.level() instanceof ServerLevel serverLevel)) {
            return ResourceBundle.empty();
        }
        return WorkMarketSavedData.get(serverLevel).board().findContract(action.contractId())
                .map(contract -> contract.offer().expectedOutput())
                .orElse(ResourceBundle.empty());
    }
    private boolean canStart(AgentAction action) {
        return action != null && ActionType.WOODCUT.equals(action.type())
                && npc.actorId().equals(action.actorId()) && npc.isAlive()
                && activeAction == null && !npc.isWoodcuttingActive()
                && !npc.level().isClientSide();
    }
}
