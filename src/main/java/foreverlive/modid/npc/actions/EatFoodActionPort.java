package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.npc.logic.NpcUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;

import java.util.Objects;

/** Consumes one carried food item after a bounded eating interval. */
public final class EatFoodActionPort implements AgentActionPort {
    private static final long EAT_DURATION_TICKS = 40L;
    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private AgentAction activeAction;
    private long startedAt;
    private long lastSoundAt;

    public EatFoodActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && ActionType.EAT_FOOD.equals(action.type())
                && npc.actorId().equals(action.actorId()) && activeAction == null
                && npc.isAlive() && !npc.level().isClientSide() && findFoodSlot() >= 0;
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("No food item is available to eat");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        lastSoundAt = startedAt;
        npc.getNavigation().stop();
        npc.getLookControl().setLookAt(npc.getX(), npc.getEyeY(), npc.getZ() + 1.0);
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        long now = npc.level().getGameTime();
        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "NPC is no longer alive");
            return;
        }
        int slot = findFoodSlot();
        if (slot < 0) {
            dispatcher.fail(action, now, "Carried food became unavailable before eating finished");
            return;
        }
        if (now - lastSoundAt >= 10L && now - startedAt < EAT_DURATION_TICKS) {
            npc.playSound(SoundEvents.GENERIC_EAT.value(), 0.5f, 1.0f);
            lastSoundAt = now;
        }
        if (now - startedAt < EAT_DURATION_TICKS) return;

        var stack = npc.getInventory().getItem(slot);
        if (stack.isEmpty() || !stack.has(DataComponents.FOOD)) {
            dispatcher.fail(action, now, "Food item disappeared at the moment of consumption");
            return;
        }
        NpcUtils.consumeFoodStack(npc, stack);
        npc.getInventory().setChanged();
        npc.resourceStore().snapshot();
        dispatcher.complete(action, now, "Consumed one carried food item and updated hunger");
        activeAction = null;
    }

    private int findFoodSlot() {
        for (int slot = 0; slot < npc.getInventory().getContainerSize(); slot++) {
            if (npc.getInventory().getItem(slot).has(DataComponents.FOOD)) return slot;
        }
        return -1;
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction != action) return;
        activeAction = null;
        npc.getNavigation().stop();
    }
}
