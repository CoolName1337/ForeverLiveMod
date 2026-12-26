package foreverlive.modid.npc;

import foreverlive.modid.entities.NpcEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Server-thread, world-scoped work queue for expensive planning passes.
 * At most four agents are evaluated per world tick, regardless of population.
 * Queue entries contain transient entity IDs only; no entity/world references are retained.
 */
public final class NpcPlanningScheduler {
    private static final int MAX_EVALUATIONS_PER_TICK = 4;
    private static final int MAX_PENDING = 2048;
    private static final Map<ServerLevel, QueueState> WORLDS = new WeakHashMap<>();

    private NpcPlanningScheduler() {}

    public static void request(ServerLevel level, NpcEntity npc, double priority) {
        QueueState state = WORLDS.computeIfAbsent(level, ignored -> new QueueState());
        int id = npc.getId();
        if (state.pending.contains(id) || state.queue.size() >= MAX_PENDING) return;
        state.queue.add(new Pending(id, Double.isFinite(priority) ? priority : 0.0, state.sequence++));
        state.pending.add(id);
    }

    public static void tick(ServerLevel level) {
        QueueState state = WORLDS.computeIfAbsent(level, ignored -> new QueueState());
        long now = level.getGameTime();
        if (state.lastDrainTick == now) return;
        state.lastDrainTick = now;
        for (int processed = 0; processed < MAX_EVALUATIONS_PER_TICK && !state.queue.isEmpty(); processed++) {
            Pending next = state.queue.poll();
            state.pending.remove(next.entityId());
            Entity entity = level.getEntity(next.entityId());
            if (entity instanceof NpcEntity npc && npc.isAlive()) npc.brain.evaluateScheduledPlanning();
        }
    }

    private record Pending(int entityId, double priority, long sequence) {}
    private static final class QueueState {
        private final PriorityQueue<Pending> queue = new PriorityQueue<>(
                Comparator.comparingDouble(Pending::priority).reversed().thenComparingLong(Pending::sequence));
        private final Set<Integer> pending = new HashSet<>();
        private long sequence;
        private long lastDrainTick = Long.MIN_VALUE;
    }
}
