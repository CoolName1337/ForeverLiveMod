package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryEntry;
import foreverlive.modid.npc.components.memory.MemoryTag;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Collects a useful dropped item into the NPC's real inventory.
 * Target selection is bounded to currently loaded nearby entities; navigation and
 * collision handling remain entirely vanilla. Partial inventory insertion leaves
 * the uncollected remainder in the world.
 */
public final class ItemCollectionActionPort implements AgentActionPort {
    private static final double SEARCH_RADIUS = 16.0;
    private static final double ARRIVAL_DISTANCE_SQUARED = 2.25;
    private static final long TIMEOUT_TICKS = 400L;
    private static final int MAX_REPLANS = 2;

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private final ActionType actionType;
    private final boolean collectFood;
    private final Set<UUID> attemptedTargets = new HashSet<>();

    private AgentAction activeAction;
    private ItemEntity target;
    private long startedAt;
    private int replans;

    public ItemCollectionActionPort(
            NpcEntity npc, AgentActionDispatcher dispatcher, ActionType actionType, boolean collectFood) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        this.actionType = Objects.requireNonNull(actionType, "actionType");
        this.collectFood = collectFood;
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null
                && actionType.equals(action.type())
                && npc.actorId().equals(action.actorId())
                && activeAction == null
                && npc.isAlive()
                && !npc.level().isClientSide()
                && inventoryCount() < desiredReserve()
                && findTarget() != null;
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("No suitable dropped item is available");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        replans = 0;
        attemptedTargets.clear();
        if (!selectAndApproach()) {
            clear();
            throw new IllegalStateException("Could not approach a suitable dropped item");
        }
        action.updateExplanation("Approaching dropped " + target.getItem().getHoverName().getString()
                + " at " + target.blockPosition());
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        long now = npc.level().getGameTime();

        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "NPC is no longer alive");
            return;
        }
        if (now - startedAt >= TIMEOUT_TICKS) {
            dispatcher.fail(action, now, "Item collection exceeded its time budget");
            return;
        }

        if (target == null || !target.isAlive() || !isSuitable(target)) {
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(action, now, "The selected item disappeared or became unavailable");
            return;
        }

        npc.getLookControl().setLookAt(target, 10.0f, 10.0f);
        if (npc.distanceToSqr(target) <= ARRIVAL_DISTANCE_SQUARED) {
            collectFromTarget(now);
            return;
        }

        if (npc.getNavigation().isDone()) {
            if (replans++ < MAX_REPLANS && npc.getNavigation().moveTo(target, 1.1)) return;
            dispatcher.fail(action, now, "NPC could not reach the dropped item");
        }
    }

    private void collectFromTarget(long now) {
        String itemName = target.getItem().getHoverName().getString();
        var sourcePosition = target.blockPosition();
        var offered = target.getItem().copy();
        int reserveDeficit = Math.max(0, desiredReserve() - inventoryCount());
        if (reserveDeficit == 0) {
            dispatcher.complete(activeAction, now, "Personal reserve is already satisfied; left the remaining resource in the world");
            clear();
            return;
        }
        offered.setCount(Math.min(offered.getCount(), reserveDeficit));
        int offeredCount = offered.getCount();
        var remainder = npc.getInventory().addItem(offered);
        int inserted = offeredCount - remainder.getCount();

        if (inserted <= 0) {
            dispatcher.fail(activeAction, now, "NPC inventory has no room for the item");
            return;
        }

        target.getItem().shrink(inserted);
        if (target.getItem().isEmpty()) {
            UUID collectedEntityId = target.getUUID();
            target.discard();
            npc.memory.forgetEntity(MemoryCategory.DROP, collectedEntityId);
        }
        npc.getInventory().setChanged();
        npc.resourceStore().snapshot();

        String category = collectFood ? "food" : "drink";
        dispatcher.complete(activeAction, now,
                "Collected " + inserted + " " + itemName
                        + " item(s) from " + sourcePosition + " into the NPC inventory");
        clear();
    }

    private boolean selectAndApproach() {
        ItemEntity candidate = findTarget();
        if (candidate == null) return false;
        target = candidate;
        attemptedTargets.add(candidate.getUUID());
        return npc.getNavigation().moveTo(candidate, 1.1);
    }

    private ItemEntity findTarget() {
        MemoryTag resourceTag = collectFood ? MemoryTag.FOOD : MemoryTag.WATER;
        if (inventoryCount() >= desiredReserve()) return null;
        ItemEntity best = null;
        double bestDistance = SEARCH_RADIUS * SEARCH_RADIUS;
        for (MemoryEntry entry : npc.memory.getAllByCategory(MemoryCategory.DROP)) {
            if (!entry.hasTag(MemoryTag.ITEM) || !entry.hasTag(resourceTag) || entry.getEntityId() == null) continue;
            UUID entityId = entry.getEntityId();
            if (attemptedTargets.contains(entityId)) continue;
            var entity = npc.level().getEntity(entityId);
            if (!(entity instanceof ItemEntity item) || !item.isAlive() || !isSuitable(item)) {
                // The observed entity disappeared or changed before collection. Remove only
                // that actor's fact, not every remembered drop at the same block position.
                npc.memory.forgetEntity(MemoryCategory.DROP, entityId);
                continue;
            }
            double distance = npc.distanceToSqr(item);
            if (distance <= bestDistance) {
                best = item;
                bestDistance = distance;
            }
        }
        return best;
    }

    private boolean isSuitable(ItemEntity item) {
        return collectFood
                ? item.getItem().has(DataComponents.FOOD)
                : item.getItem().is(Items.POTION) || item.getItem().has(DataComponents.POTION_CONTENTS);
    }

    private int inventoryCount() {
        int count = 0;
        for (int slot = 0; slot < npc.getInventory().getContainerSize(); slot++) {
            var stack = npc.getInventory().getItem(slot);
            if (collectFood ? stack.has(DataComponents.FOOD)
                    : stack.is(Items.POTION) || stack.has(DataComponents.POTION_CONTENTS)) count += stack.getCount();
        }
        return count;
    }

    /** Small personal buffer; acquisition stops at the reserve instead of hoarding a source. */
    private int desiredReserve() { return collectFood ? 8 : 3; }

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
