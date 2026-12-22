package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.npc.economy.WorkMarketSavedData;
import net.minecraft.server.level.ServerLevel;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryEntry;
import foreverlive.modid.npc.components.memory.MemoryTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Harvests a berry bush previously discovered and remembered by this agent. */
public final class HarvestBerryBushActionPort implements AgentActionPort {
    private static final double ARRIVAL_DISTANCE_SQUARED = 4.0;
    private static final long TIMEOUT_TICKS = 240L;
    private static final ResourceId SWEET_BERRIES = new ResourceId("minecraft:sweet_berries");
    private static final int MAX_REPLANS = 3;

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private final Set<Long> attemptedTargets = new HashSet<>();
    private AgentAction activeAction;
    private BlockPos target;
    private long startedAt;
    private int replans;

    public HarvestBerryBushActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && ActionType.GATHER_BERRIES.equals(action.type())
                && npc.actorId().equals(action.actorId()) && activeAction == null
                && npc.isAlive() && !npc.level().isClientSide()
                && canGatherForThisAction(action) && findTarget() != null;
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("No known ripe berry bush is available");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        replans = 0;
        attemptedTargets.clear();
        if (!selectAndApproach()) {
            clear();
            throw new IllegalStateException("Could not navigate to a remembered berry bush");
        }
        action.updateExplanation("Travelling to remembered ripe sweet-berry bush at " + target);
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
            dispatcher.fail(action, now, "Berry gathering exceeded its time budget");
            return;
        }
        if (!isRipeBush(target)) {
            rememberSourceUnavailable(target);
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(action, now, "Remembered berry source is no longer ripe or available");
            return;
        }
        npc.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
        if (npc.blockPosition().distSqr(target) <= ARRIVAL_DISTANCE_SQUARED) {
            harvest(now);
            return;
        }
        if (npc.getNavigation().isDone()
                && !npc.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0)) {
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(action, now, "Minecraft navigation could not reach the remembered berry bush");
        }
    }

    private void harvest(long now) {
        if (!isRipeBush(target)) {
            if (replans++ < MAX_REPLANS && selectAndApproach()) return;
            dispatcher.fail(activeAction, now, "Berry bush was harvested by someone else");
            return;
        }
        var state = npc.level().getBlockState(target);
        int count = 1 + (npc.getRandom().nextFloat() < 0.5f ? 1 : 0);
        ResourceBundle expected = expectedOutputFor(activeAction);
        long required = expected.amountOf(SWEET_BERRIES);
        int collectCount = required > 0L ? Math.toIntExact(required) : count;
        if (collectCount > count) {
            dispatcher.fail(activeAction, now, "The harvested bush did not yield the contracted berry quantity");
            return;
        }
        ItemStack berries = new ItemStack(Items.SWEET_BERRIES, collectCount);
        ItemStack remainder = npc.getInventory().addItem(berries);
        if (!remainder.isEmpty() && required > 0L) {
            dispatcher.fail(activeAction, now, "NPC inventory cannot hold the contracted berry delivery");
            return;
        }
        if (!remainder.isEmpty()) Block.popResource(npc.level(), target, remainder);
        if (count > collectCount) Block.popResource(npc.level(), target, new ItemStack(Items.SWEET_BERRIES, count - collectCount));
        // Match vanilla sweet-berry-bush harvesting: keep the plant and reset it to age 1.
        npc.level().setBlock(target, state.setValue(SweetBerryBushBlock.AGE, 1), 3);
        npc.getInventory().setChanged();
        rememberSourceUnavailable(target);
        npc.resourceStore().snapshot();
        dispatcher.complete(activeAction, now, "Harvested " + collectCount + " sweet berries from source at " + target);
        clear();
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
                .filter(entry -> entry.hasTag(MemoryTag.BERRY_BUSH) && entry.hasTag(MemoryTag.FOOD))
                .map(MemoryEntry::getPosition)
                .filter(Objects::nonNull)
                .filter(pos -> !attemptedTargets.contains(pos.asLong()) && isRipeBush(pos))
                .min(java.util.Comparator.comparingDouble(npc.blockPosition()::distSqr))
                .orElse(null);
    }

    private void rememberSourceUnavailable(BlockPos pos) {
        if (pos == null) return;
        npc.memory.forgetAt(MemoryCategory.BLOCKS, pos);
        if (npc.level().hasChunkAt(pos)
                && npc.level().getBlockState(pos).is(Blocks.SWEET_BERRY_BUSH)) {
            npc.memory.rememberBlock(MemoryCategory.BLOCKS, pos, MemoryTag.BERRY_BUSH);
        }
    }

    private boolean canGatherForThisAction(AgentAction action) {
        ResourceBundle expected = expectedOutputFor(action);
        if (expected.isEmpty()) return !hasFoodInInventory();
        return expected.amounts().entrySet().stream()
                .allMatch(entry -> entry.getKey().equals(SWEET_BERRIES) && entry.getValue() <= 2L);
    }

    private ResourceBundle expectedOutputFor(AgentAction action) {
        if (action == null || action.contractId() == null || !(npc.level() instanceof ServerLevel serverLevel)) {
            return ResourceBundle.empty();
        }
        return WorkMarketSavedData.get(serverLevel).board().findContract(action.contractId())
                .map(contract -> contract.offer().expectedOutput())
                .orElse(ResourceBundle.empty());
    }
    private boolean hasFoodInInventory() {
        for (int slot = 0; slot < npc.getInventory().getContainerSize(); slot++) {
            if (npc.getInventory().getItem(slot).has(net.minecraft.core.component.DataComponents.FOOD)) return true;
        }
        return false;
    }

    private boolean isRipeBush(BlockPos pos) {
        if (pos == null || !npc.level().hasChunkAt(pos)) return false;
        var state = npc.level().getBlockState(pos);
        return state.is(Blocks.SWEET_BERRY_BUSH) && state.getValue(SweetBerryBushBlock.AGE) >= 2;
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
