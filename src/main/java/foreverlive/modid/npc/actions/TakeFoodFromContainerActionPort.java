package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryEntry;
import foreverlive.modid.npc.components.memory.MemoryTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Travels to a remembered container, inspects its real contents, and takes food if present. */
public final class TakeFoodFromContainerActionPort implements AgentActionPort {
    private static final double ARRIVAL_DISTANCE_SQUARED = 4.0;
    private static final long TIMEOUT_TICKS = 300L;
    private static final long STOCK_KNOWLEDGE_TTL = 1_200L;
    private static final int MAX_REPLANS = 4;

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private final Set<Long> attemptedTargets = new HashSet<>();
    private AgentAction activeAction;
    private BlockPos target;
    private long startedAt;
    private int replans;

    public TakeFoodFromContainerActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && ActionType.TAKE_FOOD_FROM_CONTAINER.equals(action.type())
                && npc.actorId().equals(action.actorId()) && activeAction == null
                && npc.isAlive() && !npc.level().isClientSide()
                && !hasFoodInInventory() && findTarget() != null;
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("No remembered food container is available");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        replans = 0;
        attemptedTargets.clear();
        if (!selectAndApproach()) {
            clear();
            throw new IllegalStateException("Could not navigate to a remembered food container");
        }
        action.updateExplanation("Travelling to remembered food container at " + target);
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        long now = npc.level().getGameTime();
        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "NPC is no longer alive");
            return;
        }
        if (hasFoodInInventory()) {
            dispatcher.complete(action, now, "Food is already available in the NPC inventory");
            clear();
            return;
        }
        if (now - startedAt >= TIMEOUT_TICKS) {
            dispatcher.fail(action, now, "Container search exceeded its time budget");
            return;
        }
        if (!isKnownContainer(target)) {
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(action, now, "Remembered container no longer exists");
            return;
        }
        if (npc.blockPosition().distSqr(target) <= ARRIVAL_DISTANCE_SQUARED) {
            inspectAndTake(now);
            return;
        }
        if (npc.getNavigation().isDone()
                && !npc.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0)) {
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(action, now, "Minecraft navigation could not reach the remembered container");
        }
    }

    private void inspectAndTake(long now) {
        if (!(npc.level().getBlockEntity(target) instanceof Container container)) {
            npc.memory.invalidate(MemoryCategory.BLOCKS, target);
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(activeAction, now, "The remembered container is no longer accessible");
            return;
        }

        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            var source = container.getItem(slot);
            if (source.isEmpty() || !source.has(DataComponents.FOOD)) continue;
            var offered = source.copy();
            int offeredCount = offered.getCount();
            var remainder = npc.getInventory().addItem(offered);
            int inserted = offeredCount - remainder.getCount();
            if (inserted <= 0) {
                dispatcher.fail(activeAction, now, "NPC inventory has no room for food");
                return;
            }
            source.shrink(inserted);
            container.setChanged();
            npc.getInventory().setChanged();
            MemoryTag stockTag = hasFood(container) ? MemoryTag.FOOD : MemoryTag.EMPTY_FOOD;
            npc.memory.rememberBlockObservation(MemoryCategory.BLOCKS, target,
                    STOCK_KNOWLEDGE_TTL, MemoryTag.CHEST, stockTag);
            npc.resourceStore().snapshot();
            dispatcher.complete(activeAction, now,
                    "Transferred " + inserted + " food item(s) from container at " + target);
            clear();
            return;
        }

        // An empty result is temporary knowledge: another agent/player may restock it later.
        npc.memory.rememberBlockObservation(MemoryCategory.BLOCKS, target,
                STOCK_KNOWLEDGE_TTL, MemoryTag.CHEST, MemoryTag.EMPTY_FOOD);
        if (replans++ < MAX_REPLANS && selectAndApproach()) return;
        dispatcher.fail(activeAction, now, "Inspected known containers; none currently contained food");
    }

    private boolean selectAndApproach() {
        BlockPos candidate = findTarget();
        if (candidate == null) return false;
        target = candidate;
        attemptedTargets.add(candidate.asLong());
        return npc.getNavigation().moveTo(candidate.getX() + 0.5, candidate.getY(), candidate.getZ() + 0.5, 1.0);
    }

    private BlockPos findTarget() {
        return npc.memory.getAllByCategory(MemoryCategory.BLOCKS).stream()
                .filter(entry -> entry.hasTag(MemoryTag.CHEST) && !entry.hasTag(MemoryTag.EMPTY_FOOD))
                .map(MemoryEntry::getPosition)
                .filter(Objects::nonNull)
                .filter(pos -> !attemptedTargets.contains(pos.asLong()) && isKnownContainer(pos))
                .min(java.util.Comparator.comparingDouble(npc.blockPosition()::distSqr))
                .orElse(null);
    }

    private boolean hasFood(Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            var stack = container.getItem(slot);
            if (!stack.isEmpty() && stack.has(DataComponents.FOOD)) return true;
        }
        return false;
    }

    private boolean isKnownContainer(BlockPos pos) {
        return pos != null && npc.level().hasChunkAt(pos)
                && npc.level().getBlockEntity(pos) instanceof Container;
    }

    private boolean hasFoodInInventory() {
        for (int slot = 0; slot < npc.getInventory().getContainerSize(); slot++) {
            if (npc.getInventory().getItem(slot).has(DataComponents.FOOD)) return true;
        }
        return false;
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction != action) return;
        npc.getNavigation().stop();
        clear();
    }

    private void clear() {
        activeAction = null;
        target = null;
        attemptedTargets.clear();
        replans = 0;
    }
}
