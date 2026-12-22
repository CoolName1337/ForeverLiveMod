package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryTag;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Harvests a mature, previously observed wheat crop and replants it when a seed
 * is available. The executor never searches unseen terrain: targets come from
 * the agent's remembered crop observations.
 */
public final class FarmCropsActionPort implements AgentActionPort {
    private static final double ARRIVAL_DISTANCE_SQUARED = 4.0;
    private static final long TIMEOUT_TICKS = 300L;
    private static final int MAX_REPLANS = 2;

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private AgentAction activeAction;
    private BlockPos target;
    private long startedAt;
    private int replans;

    public FarmCropsActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && ActionType.FARM_CROPS.equals(action.type())
                && npc.actorId().equals(action.actorId()) && activeAction == null
                && npc.isAlive() && !npc.level().isClientSide() && findTarget() != null;
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("No remembered mature wheat crop is available");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        replans = 0;
        if (!selectAndApproach()) {
            clear();
            throw new IllegalStateException("Could not navigate to the remembered wheat crop");
        }
        action.updateExplanation("Travelling to remembered mature wheat crop at " + target);
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        long now = npc.level().getGameTime();
        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "Farmer is no longer alive");
            return;
        }
        if (now - startedAt >= TIMEOUT_TICKS) {
            dispatcher.fail(action, now, "Crop farming exceeded its time budget");
            return;
        }
        if (!isMatureWheat(target)) {
            forgetCrop(target);
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(action, now, "Remembered crop is no longer mature or available");
            return;
        }
        npc.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
        if (npc.blockPosition().distSqr(target) <= ARRIVAL_DISTANCE_SQUARED) {
            harvestAndReplant(now);
            return;
        }
        if (npc.getNavigation().isDone()
                && !npc.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0)) {
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(action, now, "Minecraft navigation could not reach the remembered crop");
        }
    }

    private void harvestAndReplant(long now) {
        if (!(npc.level() instanceof ServerLevel level) || !isMatureWheat(target)) {
            dispatcher.fail(activeAction, now, "Crop changed before harvest");
            return;
        }
        var state = level.getBlockState(target);
        List<ItemStack> drops = new ArrayList<>(Block.getDrops(
                state, level, target, level.getBlockEntity(target), npc, ItemStack.EMPTY)
                .stream().map(ItemStack::copy).toList());

        boolean farmland = level.getBlockState(target.below()).is(Blocks.FARMLAND);
        boolean seedFromDrops = farmland && removeOneSeedFromDrops(drops);

        if (!level.destroyBlock(target, false, npc)) {
            dispatcher.fail(activeAction, now, "Minecraft rejected the crop harvest");
            return;
        }

        boolean hasReplantSeed = seedFromDrops || (farmland && consumeOneSeedFromInventory());
        boolean replanted = farmland && hasReplantSeed
                && level.setBlock(target, Blocks.WHEAT.defaultBlockState(), 3);
        if (hasReplantSeed && !replanted) {
            ItemStack seedRemainder = npc.getInventory().addItem(new ItemStack(Items.WHEAT_SEEDS, 1));
            if (!seedRemainder.isEmpty()) Block.popResource(level, target, seedRemainder);
        }
        for (ItemStack drop : drops) {
            if (drop.isEmpty()) continue;
            ItemStack remainder = npc.getInventory().addItem(drop);
            if (!remainder.isEmpty()) Block.popResource(level, target, remainder);
        }
        npc.getInventory().setChanged();
        if (replanted) {
            npc.memory.forgetAt(MemoryCategory.BLOCKS, target);
            npc.memory.rememberBlock(MemoryCategory.BLOCKS, target, MemoryTag.CROP);
        } else {
            forgetCrop(target);
        }
        npc.resourceStore().snapshot();
        dispatcher.complete(activeAction, now, replanted
                ? "Harvested mature wheat, collected its drops, and replanted the farmland"
                : "Harvested mature wheat and collected its drops; no seed or farmland was available to replant");
        clear();
    }

    private boolean removeOneSeedFromDrops(List<ItemStack> drops) {
        for (ItemStack stack : drops) {
            if (stack.is(Items.WHEAT_SEEDS) && !stack.isEmpty()) {
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }

    private boolean consumeOneSeedFromInventory() {
        for (int slot = 0; slot < npc.getInventory().getContainerSize(); slot++) {
            ItemStack stack = npc.getInventory().getItem(slot);
            if (stack.is(Items.WHEAT_SEEDS) && !stack.isEmpty()) {
                stack.shrink(1);
                if (stack.isEmpty()) npc.getInventory().setItem(slot, ItemStack.EMPTY);
                return true;
            }
        }
        return false;
    }

    private boolean selectAndApproach() {
        BlockPos candidate = findTarget();
        if (candidate == null) return false;
        target = candidate;
        return npc.getNavigation().moveTo(candidate.getX() + 0.5, candidate.getY(), candidate.getZ() + 0.5, 1.0);
    }

    private BlockPos findTarget() {
        return npc.memory.getAllByCategory(MemoryCategory.BLOCKS).stream()
                .filter(entry -> entry.hasTag(MemoryTag.RIPE_CROP))
                .map(foreverlive.modid.npc.components.memory.MemoryEntry::getPosition)
                .filter(Objects::nonNull)
                .filter(this::isMatureWheat)
                .min(java.util.Comparator.comparingDouble(npc.blockPosition()::distSqr))
                .orElse(null);
    }

    private boolean isMatureWheat(BlockPos pos) {
        if (pos == null || !npc.level().hasChunkAt(pos)) return false;
        var state = npc.level().getBlockState(pos);
        return state.is(Blocks.WHEAT) && state.getValue(CropBlock.AGE) >= 7;
    }

    private void forgetCrop(BlockPos pos) {
        if (pos != null) npc.memory.forgetAt(MemoryCategory.BLOCKS, pos);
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
        replans = 0;
    }
}
