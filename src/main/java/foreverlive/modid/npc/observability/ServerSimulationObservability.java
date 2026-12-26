package foreverlive.modid.npc.observability;

import foreverlive.modid.domain.observability.SimulationObservability;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Minecraft lifecycle adapter that scopes observability to a server world.
 * The weak keys avoid retaining unloaded worlds; domain services do not hold
 * references back to ServerLevel.
 */
public final class ServerSimulationObservability {
    private static final int EVENT_CAPACITY = 512;
    private static final Map<ServerLevel, SimulationObservability> WORLDS = new WeakHashMap<>();

    private ServerSimulationObservability() {}

    public static synchronized SimulationObservability get(ServerLevel level) {
        return WORLDS.computeIfAbsent(level, ignored -> new SimulationObservability(EVENT_CAPACITY));
    }
}
