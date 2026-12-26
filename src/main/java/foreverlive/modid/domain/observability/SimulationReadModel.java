package foreverlive.modid.domain.observability;

import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Incrementally maintained read model. Writers publish changed snapshots;
 * readers never walk live NPCs or trigger simulation work.
 */
public final class SimulationReadModel {
    private final Map<ActorId, AgentSimulationSnapshot> agents = new LinkedHashMap<>();

    public synchronized void upsert(AgentSimulationSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        agents.put(snapshot.actorId(), snapshot);
    }

    public synchronized Optional<AgentSimulationSnapshot> find(ActorId actorId) {
        return Optional.ofNullable(agents.get(Objects.requireNonNull(actorId, "actorId")));
    }

    public synchronized List<AgentSimulationSnapshot> agents() {
        return List.copyOf(new ArrayList<>(agents.values()));
    }

    public synchronized boolean remove(ActorId actorId) {
        return agents.remove(Objects.requireNonNull(actorId, "actorId")) != null;
    }

    public synchronized int size() {
        return agents.size();
    }
}
