package foreverlive.modid.npc.exploration;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/**
 * Executes the domain EXPLORE action using Minecraft's own random-position sampling
 * and navigation. It never implements pathfinding or loads chunks to reach a target.
 */
public final class ExplorationActionPort implements AgentActionPort {
    private static final int SEARCH_RADIUS = 12;
    private static final int SEARCH_VERTICAL_RANGE = 7;
    private static final int MAX_REPLANS = 3;
    private static final long ACTION_TIMEOUT_TICKS = 600L;
    private static final long REPLAN_DELAY_TICKS = 20L;

    private final NpcEntity npc;
    private final ActionType actionType;
    private final AgentActionDispatcher dispatcher;
    private AgentAction activeAction;
    private BlockPos target;
    private long startedAt;
    private long nextReplanAt;
    private int replans;

    public ExplorationActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this(npc, dispatcher, ActionType.EXPLORE);
    }

    public ExplorationActionPort(NpcEntity npc, AgentActionDispatcher dispatcher, ActionType actionType) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        this.actionType = Objects.requireNonNull(actionType, "actionType");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null
                && actionType.equals(action.type())
                && npc.actorId().equals(action.actorId())
                && activeAction == null
                && !npc.level().isClientSide()
                && npc.isAlive();
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("NPC cannot start exploration");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        replans = 0;
        nextReplanAt = 0L;
        if (!chooseAndNavigate()) {
            dispatcher.fail(action, startedAt, "Minecraft could not find a reachable exploration position");
        }
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;

        long now = npc.level().getGameTime();
        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "NPC is no longer alive");
            return;
        }
        if (now - startedAt >= ACTION_TIMEOUT_TICKS) {
            dispatcher.fail(action, now, "Exploration exceeded its time budget");
            return;
        }

        if (target == null) {
            if (now >= nextReplanAt && !chooseAndNavigate()) {
                dispatcher.fail(action, now, "No further reachable exploration position was found");
            }
            return;
        }

        double distanceSquared = npc.distanceToSqr(
                target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
        if (distanceSquared <= 4.0) {
            npc.getNavigation().stop();
            npc.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 1.0, target.getZ() + 0.5);
            dispatcher.complete(action, now, "Reached an exploration waypoint at " + target);
            clearRuntimeState();
            return;
        }

        if (npc.getNavigation().isDone() && now >= nextReplanAt) {
            if (replans >= MAX_REPLANS || !chooseAndNavigate()) {
                dispatcher.fail(action, now, "Navigation ended before reaching the exploration waypoint");
            }
        }
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction != action) return;
        npc.getNavigation().stop();
        clearRuntimeState();
    }

    private boolean chooseAndNavigate() {
        Vec3 candidate = DefaultRandomPos.getPos(npc, SEARCH_RADIUS, SEARCH_VERTICAL_RANGE);
        if (candidate == null) return false;

        BlockPos candidateBlock = BlockPos.containing(candidate);
        if (!npc.level().hasChunkAt(candidateBlock)) return false;

        boolean accepted = npc.getNavigation().moveTo(
                candidate.x, candidate.y, candidate.z, 1.0);
        if (!accepted) return false;

        target = candidateBlock.immutable();
        if (activeAction != null) {
            String intent = ActionType.SEARCH_FOR_FOOD.equals(actionType) ? "Searching for food" : "Exploring";
            activeAction.updateExplanation(intent + " via Minecraft waypoint " + target);
        }
        replans++;
        nextReplanAt = npc.level().getGameTime() + REPLAN_DELAY_TICKS;
        return true;
    }

    private void clearRuntimeState() {
        activeAction = null;
        target = null;
        replans = 0;
    }
}
