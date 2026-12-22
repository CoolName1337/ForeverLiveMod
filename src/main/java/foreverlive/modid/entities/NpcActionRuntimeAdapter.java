package foreverlive.modid.entities;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionRuntime;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.observability.SimulationEventType;
import foreverlive.modid.npc.actions.*;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.npc.exploration.ExplorationActionPort;
import foreverlive.modid.npc.production.WoodcuttingActionPort;
import foreverlive.modid.npc.social.SocializeActionPort;

import java.util.Objects;

/**
 * Owns the per-NPC action registry and the single active action lifecycle.
 * NpcEntity remains the Minecraft actor adapter and delegates runtime concerns here.
 */
public final class NpcActionRuntimeAdapter implements AgentActionRuntime {
    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher = new AgentActionDispatcher();
    private AgentAction activeAction;

    public NpcActionRuntimeAdapter(NpcEntity npc) {
        this.npc = Objects.requireNonNull(npc, "npc");
        register(ActionType.WOODCUT, new WoodcuttingActionPort(npc, dispatcher));
        register(ActionType.EXPLORE, new ExplorationActionPort(npc, dispatcher));
        register(ActionType.SEARCH_FOR_FOOD,
                new ExplorationActionPort(npc, dispatcher, ActionType.SEARCH_FOR_FOOD));
        register(ActionType.SOCIALIZE, new SocializeActionPort(npc, dispatcher));
        register(ActionType.COLLECT_FOOD, new ItemCollectionActionPort(npc, dispatcher, ActionType.COLLECT_FOOD, true));
        register(ActionType.COLLECT_DRINK, new ItemCollectionActionPort(npc, dispatcher, ActionType.COLLECT_DRINK, false));
        register(ActionType.GATHER_BERRIES, new HarvestBerryBushActionPort(npc, dispatcher));
        register(ActionType.TAKE_FOOD_FROM_CONTAINER, new TakeFoodFromContainerActionPort(npc, dispatcher));
        register(ActionType.EAT_FOOD, new EatFoodActionPort(npc, dispatcher));
        register(ActionType.DRINK, new BehaviorActionPort(npc, dispatcher, NeedType.THIRST, ActionType.DRINK));
        register(ActionType.RESTROOM, new RestroomActionPort(npc, dispatcher));
        register(ActionType.SLEEP, new BehaviorActionPort(npc, dispatcher, NeedType.SLEEP, ActionType.SLEEP));
        register(ActionType.DEFEND, new BehaviorActionPort(npc, dispatcher, NeedType.SAFETY, ActionType.DEFEND));
        register(ActionType.IDLE, new BehaviorActionPort(npc, dispatcher, NeedType.IDLE, ActionType.IDLE));
        register(ActionType.BUILD_SHELTER, new ConstructionActionPort(npc, dispatcher, ActionType.BUILD_SHELTER));
        register(ActionType.BUILD_CAMPFIRE, new ConstructionActionPort(npc, dispatcher, ActionType.BUILD_CAMPFIRE));
        register(ActionType.TRANSPORT, new TransportActionPort(npc, dispatcher));
        register(ActionType.FARM_CROPS, new FarmCropsActionPort(npc, dispatcher));
    }

    private void register(ActionType type, foreverlive.modid.application.action.AgentActionPort port) {
        dispatcher.register(type, port);
    }

    public AgentAction activeAction() {
        return activeAction;
    }

    public boolean isIdleActionRunning() {
        return isRunning() && ActionType.IDLE.equals(activeAction.type());
    }

    public boolean isRunning() {
        return activeAction != null && activeAction.status() == AgentAction.Status.RUNNING;
    }

    public boolean startAction(AgentAction action, long now, String reason) {
        if (isRunning()) return false;
        boolean dispatched = dispatcher.start(action, now, reason);
        if (!dispatched) {
            if (action.status() == AgentAction.Status.FAILED) {
                npc.recordActionEvent(action, SimulationEventType.ACTION_FAILED, now, action.explanation());
            }
            return false;
        }
        if (action.status() != AgentAction.Status.RUNNING) {
            if (action.status() == AgentAction.Status.FAILED) {
                npc.recordActionEvent(action, SimulationEventType.ACTION_FAILED, now, action.explanation());
            }
            return false;
        }
        activeAction = action;
        npc.recordActionEvent(action, SimulationEventType.ACTION_STARTED, now, action.explanation());
        return true;
    }

    @Override
    public boolean start(AgentAction action, long now, String reason) {
        return startAction(action, now, reason);
    }

    @Override
    public void tick(AgentAction action, long now) {
        if (activeAction != action) return;
        if (action.status() == AgentAction.Status.RUNNING) dispatcher.tick(action, now);
        if (action.status() == AgentAction.Status.RUNNING) return;

        SimulationEventType eventType = switch (action.status()) {
            case COMPLETED -> SimulationEventType.ACTION_COMPLETED;
            case FAILED -> SimulationEventType.ACTION_FAILED;
            case CANCELLED -> SimulationEventType.ACTION_CANCELLED;
            default -> null;
        };
        if (eventType != null) {
            npc.recordActionEvent(action, eventType, now, action.explanation());
        }
        if (ActionType.EXPLORE.equals(action.type())) {
            NeedState curiosity = npc.agentState().getNeed(foreverlive.modid.domain.agent.NeedId.EXPLORE);
            if (curiosity != null) {
                if (action.status() == AgentAction.Status.COMPLETED) curiosity.setValue(100.0f);
                else if (action.status() == AgentAction.Status.FAILED) curiosity.setValue(85.0f);
            }
        }
        activeAction = null;
    }

    @Override
    public void cancel(AgentAction action, long now, String reason) {
        if (activeAction != action) return;
        if (action.status() == AgentAction.Status.RUNNING) {
            dispatcher.cancel(action, now, reason);
            npc.recordActionEvent(action, SimulationEventType.ACTION_CANCELLED, now, reason);
        }
        activeAction = null;
    }

    public void tickActive(long now) {
        AgentAction action = activeAction;
        if (action != null) tick(action, now);
    }

    public void stopActive(long now, String reason) {
        AgentAction action = activeAction;
        if (action != null) cancel(action, now, reason);
    }
}
