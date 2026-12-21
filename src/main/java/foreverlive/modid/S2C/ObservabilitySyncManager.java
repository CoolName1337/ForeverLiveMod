package foreverlive.modid.S2C;

import foreverlive.modid.domain.observability.AgentSimulationSnapshot;
import foreverlive.modid.domain.observability.SimulationEvent;
import foreverlive.modid.domain.observability.SimulationObservability;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.observability.ServerSimulationObservability;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Server-thread-only, per-world dashboard subscriptions. Dashboard access is read-only. */
public final class ObservabilitySyncManager {
    private static final int MAX_AGENTS_PER_PACKET = 64;
    private static final int MAX_EVENTS_PER_PACKET = 64;
    private static final Map<ServerLevel, Map<UUID, Long>> SUBSCRIPTIONS = new WeakHashMap<>();

    private ObservabilitySyncManager() {}

    public static void request(ServerPlayer player, ObservabilityRequestPayload request) {
        ServerLevel level = (ServerLevel) player.level();
        Map<UUID, Long> subscribers = SUBSCRIPTIONS.computeIfAbsent(level, ignored -> new HashMap<>());
        if (!request.open()) {
            subscribers.remove(player.getUUID());
            if (subscribers.isEmpty()) SUBSCRIPTIONS.remove(level);
            return;
        }
        long cursor = request.fullSnapshot() ? -1L : Math.max(0L, request.cursor());
        long next = send(level, player, cursor);
        subscribers.put(player.getUUID(), next);
    }

    public static void flush(MinecraftServer server) {
        Iterator<Map.Entry<ServerLevel, Map<UUID, Long>>> worlds = SUBSCRIPTIONS.entrySet().iterator();
        while (worlds.hasNext()) {
            var worldEntry = worlds.next();
            ServerLevel level = worldEntry.getKey();
            Map<UUID, Long> subscribers = worldEntry.getValue();
            Iterator<Map.Entry<UUID, Long>> players = subscribers.entrySet().iterator();
            while (players.hasNext()) {
                var subscription = players.next();
                ServerPlayer player = server.getPlayerList().getPlayer(subscription.getKey());
                if (player == null || player.level() != level) {
                    players.remove();
                    continue;
                }
                long cursor = subscription.getValue();
                if (cursor < 0L) {
                    subscription.setValue(send(level, player, cursor));
                    continue;
                }
                SimulationObservability observability = ServerSimulationObservability.get(level);
                if (observability.eventJournal().latestSequence() > cursor) {
                    long next = send(level, player, cursor);
                    subscription.setValue(next);
                }
                if (level.getGameTime() % 20L == 0L) {
                    ServerPlayNetworking.send(player, WorkMarketPayload.snapshot(level));
                }
            }
            if (subscribers.isEmpty()) worlds.remove();
        }
    }

    private static long send(ServerLevel level, ServerPlayer player, long cursor) {
        SimulationObservability observability = ServerSimulationObservability.get(level);
        var journal = observability.eventJournal();
        boolean full = cursor < 0L || journal.hasGapAfter(cursor);
        List<ObservabilityPayload.AgentData> agents = new ArrayList<>();
        List<ObservabilityPayload.EventData> events = new ArrayList<>();
        long latest = full ? journal.latestSequence() : Math.max(0L, cursor);
        Map<ActorId, NpcEntity> liveAgents = new LinkedHashMap<>();
        for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
            if (entity instanceof NpcEntity npc && npc.isAlive()) liveAgents.put(npc.actorId(), npc);
        }

        if (full) {
            for (AgentSimulationSnapshot snapshot : observability.readModel().agents()) {
                agents.add(ObservabilityPayload.from(snapshot, liveAgents.get(snapshot.actorId())));
            }
            for (SimulationEvent event : journal.readAfter(Math.max(journal.oldestSequence() - 1L, journal.latestSequence() - MAX_EVENTS_PER_PACKET), MAX_EVENTS_PER_PACKET)) {
                events.add(ObservabilityPayload.from(event));
            }
        } else {
            List<SimulationEvent> changes = journal.readAfter(cursor, MAX_EVENTS_PER_PACKET);
            Set<ActorId> changedActors = new LinkedHashSet<>();
            for (SimulationEvent event : changes) {
                events.add(ObservabilityPayload.from(event));
                if (event.type() != foreverlive.modid.domain.observability.SimulationEventType.AGENT_REMOVED)
                    changedActors.add(event.actorId());
                latest = Math.max(latest, event.sequence());
            }
            Map<ActorId, AgentSimulationSnapshot> changedSnapshots = new LinkedHashMap<>();
            long recentBoundary = Math.max(0L, level.getGameTime() - 20L);
            for (AgentSimulationSnapshot snapshot : observability.readModel().agents()) {
                if (snapshot.observedAtGameTime() >= recentBoundary) {
                    changedSnapshots.put(snapshot.actorId(), snapshot);
                }
            }
            for (ActorId actorId : changedActors) {
                observability.readModel().find(actorId).ifPresent(snapshot ->
                        changedSnapshots.put(actorId, snapshot));
            }
            for (AgentSimulationSnapshot snapshot : changedSnapshots.values()) {
                agents.add(ObservabilityPayload.from(snapshot, liveAgents.get(snapshot.actorId())));
            }
        }

        if (agents.size() > MAX_AGENTS_PER_PACKET) {
            for (int start = 0; start < agents.size(); start += MAX_AGENTS_PER_PACKET) {
                int end = Math.min(start + MAX_AGENTS_PER_PACKET, agents.size());
                ServerPlayNetworking.send(player, new ObservabilityPayload(
                        full && start == 0, latest, agents.subList(start, end),
                        start == 0 ? events : List.of()));
            }
        } else {
            ServerPlayNetworking.send(player, new ObservabilityPayload(full, latest, agents, events));
        }
        ServerPlayNetworking.send(player, WorkMarketPayload.snapshot(level));
        return latest;
    }
}