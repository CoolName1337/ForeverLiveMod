package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.npc.data.behaviors.Behavior;
import foreverlive.modid.npc.logic.BehaviorRegistry;

import java.util.Objects;

/** Executes a Minecraft behavior under the shared AgentAction lifecycle. */
public final class BehaviorActionPort implements AgentActionPort {
    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private final NeedType needType;
    private final ActionType actionType;
    private Behavior activeBehavior;

    public BehaviorActionPort(NpcEntity npc, AgentActionDispatcher dispatcher,
                              NeedType needType, ActionType actionType) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        this.needType = Objects.requireNonNull(needType, "needType");
        this.actionType = Objects.requireNonNull(actionType, "actionType");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && actionType.equals(action.type())
                && npc.actorId().equals(action.actorId())
                && npc.isAlive() && !npc.level().isClientSide();
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalArgumentException("Unsupported behavior action");
        activeBehavior = BehaviorRegistry.create(needType);
        if (activeBehavior == null) throw new IllegalStateException("No behavior factory for " + needType);
        activeBehavior.onStart(npc);
    }

    @Override
    public void tick(AgentAction action) {
        Behavior behavior = activeBehavior;
        if (behavior == null) throw new IllegalStateException("Behavior action was not started");
        behavior.onUpdate(npc);
        if (behavior == activeBehavior && behavior.isFinished(npc)) {
            // Completion is terminal too: release behavior-owned Minecraft state (sleep pose,
            // look targets, threat references) before the action leaves the runtime.
            activeBehavior = null;
            behavior.onStop(npc);
            dispatcher.complete(action, npc.level().getGameTime(),
                    needType.name().toLowerCase() + " behavior completed");
        }
    }

    @Override
    public void stop(AgentAction action, String reason) {
        Behavior behavior = activeBehavior;
        activeBehavior = null;
        if (behavior != null) behavior.onStop(npc);
        npc.getNavigation().stop();
    }
}
