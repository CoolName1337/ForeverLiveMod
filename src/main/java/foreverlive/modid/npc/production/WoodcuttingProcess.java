package foreverlive.modid.npc.production;

import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.proccessing.NeedType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/**
 * Minecraft adapter for the woodcutting production process.
 *
 * <p>This is an explicitly assigned task, not an always-on NPC behavior. It performs
 * bounded target sampling, delegates movement to vanilla navigation, and lets the
 * server world perform the actual block removal and loot calculation.</p>
 */
public final class WoodcuttingProcess {
    private static final int UPDATE_INTERVAL = 5;
    private static final int SEARCH_INTERVAL = 40;
    private static final int SEARCH_SAMPLES = 24;
    private static final int SEARCH_RADIUS = 8;
    private static final int PATH_RETRY_INTERVAL = 20;
    private static final Direction[] HORIZONTAL_DIRECTIONS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private enum State { INACTIVE, SEARCHING, APPROACHING, CHOPPING }

    private final NpcEntity npc;
    private State state = State.INACTIVE;
    private BlockPos target;
    private BlockPos standPosition;
    private long nextSearchTick;
    private long nextPathTick;
    private long lastUpdateTick;
    private int swingCooldown;
    private float breakProgress;
    private Runnable onCompleted;
    private Consumer<String> onFailed;
    private int unsuccessfulSearches;
    private ResourceBundle expectedOutput = ResourceBundle.empty();

    public WoodcuttingProcess(NpcEntity npc) {
        this.npc = npc;
    }

    public boolean isActive() {
        return state != State.INACTIVE;
    }

    public void start() {
        start(null, null);
    }

    /** Starts one bounded work action and reports only an observed completion or failure. */
    public void start(Runnable onCompleted, Consumer<String> onFailed) {
        start(onCompleted, onFailed, ResourceBundle.empty());
    }

    /** Restricts harvesting to log types that satisfy the accepted work contract. */
    public void start(Runnable onCompleted, Consumer<String> onFailed, ResourceBundle expectedOutput) {
        if (npc.level().isClientSide()) return;
        this.expectedOutput = expectedOutput == null ? ResourceBundle.empty() : expectedOutput;
        this.onCompleted = onCompleted;
        this.onFailed = onFailed;
        unsuccessfulSearches = 0;
        state = State.SEARCHING;
        target = null;
        standPosition = null;
        breakProgress = 0.0f;
        nextSearchTick = 0L;
        nextPathTick = 0L;
        lastUpdateTick = npc.level().getGameTime();
    }

    public void stop() {
        if (state == State.INACTIVE) return;
        state = State.INACTIVE;
        target = null;
        standPosition = null;
        breakProgress = 0.0f;
        onCompleted = null;
        onFailed = null;
        expectedOutput = ResourceBundle.empty();
        npc.getNavigation().stop();
    }

    private void completeAction() {
        Runnable callback = onCompleted;
        resetAfterAction();
        if (callback != null) callback.run();
    }

    private void failAction(String reason) {
        Consumer<String> callback = onFailed;
        resetAfterAction();
        if (callback != null) callback.accept(reason);
    }

    private void resetAfterAction() {
        state = State.INACTIVE;
        target = null;
        standPosition = null;
        breakProgress = 0.0f;
        onCompleted = null;
        onFailed = null;
        expectedOutput = ResourceBundle.empty();
        npc.getNavigation().stop();
    }

    public void tick() {
        if (state == State.INACTIVE || npc.level().isClientSide()) return;
        if (!npc.isAlive()) {
            stop();
            return;
        }

        long now = npc.level().getGameTime();
        if ((now + npc.getId()) % UPDATE_INTERVAL != 0L) return;

        // Survival and safety goals always pre-empt production work.
        if (npc.brain.getCurrentGoal() != NeedType.IDLE) {
            lastUpdateTick = now;
            return;
        }

        int elapsedTicks = (int) Math.max(1L, Math.min(UPDATE_INTERVAL, now - lastUpdateTick));
        lastUpdateTick = now;

        switch (state) {
            case SEARCHING -> searchForLog(now);
            case APPROACHING -> approachTarget(now);
            case CHOPPING -> chopTarget(elapsedTicks);
            case INACTIVE -> { }
        }
    }

    private void searchForLog(long now) {
        if (now < nextSearchTick) return;
        nextSearchTick = now + SEARCH_INTERVAL;

        ServerLevel level = (ServerLevel) npc.level();
        BlockPos origin = npc.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;

        // Fixed-budget randomized probes; never scan a full cube or force-load a chunk.
        for (int sample = 0; sample < SEARCH_SAMPLES; sample++) {
            int x = origin.getX() + npc.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS;
            int y = origin.getY() + npc.getRandom().nextInt(4) - 1;
            int z = origin.getZ() + npc.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS;
            BlockPos candidate = new BlockPos(x, y, z);

            if (!level.hasChunkAt(candidate)) continue;
            BlockState blockState = level.getBlockState(candidate);
            if (!blockState.is(BlockTags.LOGS)) continue;
            if (!matchesExpectedOutput(blockState)) continue;

            double distance = npc.distanceToSqr(x + 0.5, y + 0.5, z + 0.5);
            if (distance > 36.0 || distance >= bestDistance) continue;
            best = candidate.immutable();
            bestDistance = distance;
        }

        if (best != null) {
            target = best;
            state = State.APPROACHING;
            nextPathTick = 0L;
        } else if (onCompleted != null && ++unsuccessfulSearches >= 30) {
            failAction("No reachable log was found after 30 bounded searches");
        }
    }

    private void approachTarget(long now) {
        if (!isValidLog()) {
            clearTarget();
            return;
        }

        if (distanceToTarget() <= 6.25) {
            npc.getNavigation().stop();
            state = State.CHOPPING;
            breakProgress = 0.0f;
            return;
        }

        if (now < nextPathTick && !npc.getNavigation().isDone()) return;
        nextPathTick = now + PATH_RETRY_INTERVAL;

        BlockPos candidateStand = findStandPosition();
        if (candidateStand == null) {
            clearTarget();
            nextSearchTick = now + SEARCH_INTERVAL;
            return;
        }

        standPosition = candidateStand;
        npc.getNavigation().moveTo(
                standPosition.getX() + 0.5,
                standPosition.getY(),
                standPosition.getZ() + 0.5,
                1.0
        );
    }

    private BlockPos findStandPosition() {
        BlockPos base = npc.blockPosition();
        for (Direction direction : HORIZONTAL_DIRECTIONS) {
            BlockPos feet = new BlockPos(
                    target.getX() + direction.getStepX(),
                    base.getY(),
                    target.getZ() + direction.getStepZ()
            );
            if (!npc.level().hasChunkAt(feet)) continue;
            if (npc.level().getBlockState(feet).isAir()
                    && npc.level().getBlockState(feet.above()).isAir()
                    && npc.level().getBlockState(feet.below()).blocksMotion()) {
                return feet;
            }
        }
        return null;
    }

    private void chopTarget(int elapsedTicks) {
        if (!isValidLog()) {
            clearTarget();
            return;
        }

        if (distanceToTarget() > 6.25) {
            state = State.APPROACHING;
            nextPathTick = 0L;
            return;
        }

        BlockState blockState = npc.level().getBlockState(target);
        float hardness = blockState.getDestroySpeed(npc.level(), target);
        if (hardness < 0.0f) {
            clearTarget();
            return;
        }
        if (hardness == 0.0f) {
            breakProgress = 1.0f;
        } else {
            ItemStack tool = npc.getMainHandItem();
            float toolSpeed = tool.isEmpty() ? 1.0f : tool.getDestroySpeed(blockState);
            boolean correctTool = blockState.is(BlockTags.MINEABLE_WITH_AXE);
            float divisor = correctTool ? 30.0f : 100.0f;
            breakProgress += (toolSpeed / hardness / divisor) * elapsedTicks;
        }

        npc.getLookControl().setLookAt(
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5
        );

        swingCooldown -= elapsedTicks;
        if (swingCooldown <= 0) {
            npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            swingCooldown = 10;
        }

        if (breakProgress < 1.0f) return;

        ServerLevel level = (ServerLevel) npc.level();
        ItemStack tool = npc.getMainHandItem();
        boolean destroyed = level.destroyBlock(target, true, npc);
        if (destroyed && !tool.isEmpty() && tool.isDamageableItem()) {
            tool.hurtAndBreak(1, npc, EquipmentSlot.MAINHAND);
        }
        if (destroyed && onCompleted != null) {
            completeAction();
        } else {
            clearTarget();
            nextSearchTick = level.getGameTime() + SEARCH_INTERVAL;
        }
    }

    private boolean matchesExpectedOutput(BlockState state) {
        if (expectedOutput.isEmpty()) return true;
        var item = state.getBlock().asItem();
        if (item == net.minecraft.world.item.Items.AIR) return false;
        ResourceId itemId = new ResourceId(BuiltInRegistries.ITEM.getKey(item).toString());
        return expectedOutput.amountOf(itemId) > 0L;
    }

    private boolean isValidLog() {
        return target != null
                && npc.level().hasChunkAt(target)
                && npc.level().getBlockState(target).is(BlockTags.LOGS);
    }

    private double distanceToTarget() {
        return npc.distanceToSqr(
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5
        );
    }

    private void clearTarget() {
        target = null;
        standPosition = null;
        breakProgress = 0.0f;
        state = State.SEARCHING;
    }
}
