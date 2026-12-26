package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.proccessing.NeedType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Travels to a quiet outdoor spot and completes only after the action duration. */
public final class RestroomActionPort implements AgentActionPort {
    private static final int SEARCH_ATTEMPTS = 32;
    private static final int MAX_REPLANS = 2;
    private static final long ACTION_TIMEOUT_TICKS = 700L;
    private static final long RESTROOM_DURATION_TICKS = 80L;
    private static final double ARRIVAL_DISTANCE_SQUARED = 3.0;

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private final Set<BlockPos> attemptedSpots = new HashSet<>();
    private AgentAction activeAction;
    private BlockPos target;
    private long startedAt;
    private long arrivedAt = -1L;
    private int replans;

    public RestroomActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && ActionType.RESTROOM.equals(action.type())
                && npc.actorId().equals(action.actorId()) && activeAction == null
                && npc.isAlive() && !npc.level().isClientSide();
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalArgumentException("Unsupported restroom action");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        replans = 0;
        arrivedAt = -1L;
        attemptedSpots.clear();
        if (!selectAndApproach()) {
            clear();
            throw new IllegalStateException("No quiet, reachable restroom spot was found nearby");
        }
        action.updateExplanation("Walking to a secluded spot at " + target);
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        long now = npc.level().getGameTime();
        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "NPC died before completing the restroom action");
            return;
        }
        if (now - startedAt >= ACTION_TIMEOUT_TICKS) {
            dispatcher.fail(action, now, "Restroom action exceeded its time budget");
            return;
        }
        if (arrivedAt >= 0L) {
            if (now - arrivedAt >= RESTROOM_DURATION_TICKS) {
                npc.setNeedValue(NeedType.POOP, 100.0f);
                dispatcher.complete(action, now, "Restroom need satisfied at " + target);
                clear();
            }
            return;
        }
        if (distanceToTargetSquared() <= ARRIVAL_DISTANCE_SQUARED) {
            npc.getNavigation().stop();
            arrivedAt = now;
            action.updateExplanation("Using a secluded spot at " + target);
            return;
        }
        if (npc.getNavigation().isDone()) {
            if (replans++ < MAX_REPLANS && selectAndApproach()) {
                action.updateExplanation("Could not reach the previous spot; trying " + target);
                return;
            }
            dispatcher.fail(action, now, "NPC could not reach a suitable restroom spot");
        }
    }

    private boolean selectAndApproach() {
        BlockPos candidate = findQuietSpot();
        if (candidate == null) return false;
        target = candidate;
        attemptedSpots.add(candidate);
        return npc.getNavigation().moveTo(candidate.getX() + 0.5, candidate.getY(),
                candidate.getZ() + 0.5, 0.9);
    }

    private BlockPos findQuietSpot() {
        BlockPos origin = npc.blockPosition();
        for (int attempt = 0; attempt < SEARCH_ATTEMPTS; attempt++) {
            int radius = 6 + npc.getRandom().nextInt(9);
            int x = origin.getX() + npc.getRandom().nextInt(radius * 2 + 1) - radius;
            int z = origin.getZ() + npc.getRandom().nextInt(radius * 2 + 1) - radius;
            BlockPos candidate = npc.level().getHeightmapPos(
                    Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z)).immutable();
            if (attemptedSpots.contains(candidate) || origin.distSqr(candidate) < 25.0) continue;
            if (!npc.level().getBlockState(candidate.below()).isSolid()
                    || !npc.level().isEmptyBlock(candidate)
                    || !npc.level().isEmptyBlock(candidate.above())) continue;
            AABB privacyArea = new AABB(candidate).inflate(3.0);
            boolean occupied = !npc.level().getEntitiesOfClass(LivingEntity.class, privacyArea,
                    entity -> entity != npc && entity.isAlive()).isEmpty();
            if (!occupied) return candidate;
        }
        return null;
    }

    private double distanceToTargetSquared() {
        return npc.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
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
        arrivedAt = -1L;
        replans = 0;
        attemptedSpots.clear();
    }
}
