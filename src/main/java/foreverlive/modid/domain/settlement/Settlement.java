package foreverlive.modid.domain.settlement;

import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.shared.ActorId;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * A settlement is a persistent social and geographic aggregate, not an AI controller.
 * It records where a community is based and which agents currently belong to it.
 */
public final class Settlement {
    public static final int MAX_NAME_LENGTH = 64;
    public static final int MAX_RADIUS_BLOCKS = 512;

    private final SettlementId id;
    private final String name;
    private final WorldPosition center;
    private final int radiusBlocks;
    private final Set<ActorId> residents;

    public Settlement(SettlementId id, String name, WorldPosition center,
                      int radiusBlocks, Set<ActorId> residents) {
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "name").trim();
        if (this.name.isEmpty() || this.name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Settlement name must contain 1 to "
                    + MAX_NAME_LENGTH + " characters");
        }
        this.center = Objects.requireNonNull(center, "center");
        if (radiusBlocks < 1 || radiusBlocks > MAX_RADIUS_BLOCKS) {
            throw new IllegalArgumentException("Settlement radius must be between 1 and "
                    + MAX_RADIUS_BLOCKS + " blocks");
        }
        this.radiusBlocks = radiusBlocks;
        Objects.requireNonNull(residents, "residents");
        LinkedHashSet<ActorId> copy = new LinkedHashSet<>();
        for (ActorId resident : residents) {
            copy.add(Objects.requireNonNull(resident, "resident"));
        }
        this.residents = Set.copyOf(copy);
    }

    public static Settlement create(String name, WorldPosition center, int radiusBlocks) {
        return new Settlement(SettlementId.random(), name, center, radiusBlocks, Set.of());
    }

    public SettlementId id() { return id; }
    public String name() { return name; }
    public WorldPosition center() { return center; }
    public int radiusBlocks() { return radiusBlocks; }
    public Set<ActorId> residents() { return residents; }

    public Settlement withResident(ActorId resident) {
        Objects.requireNonNull(resident, "resident");
        if (residents.contains(resident)) return this;
        Set<ActorId> updated = new LinkedHashSet<>(residents);
        updated.add(resident);
        return new Settlement(id, name, center, radiusBlocks, updated);
    }

    public Settlement withoutResident(ActorId resident) {
        Objects.requireNonNull(resident, "resident");
        if (!residents.contains(resident)) return this;
        Set<ActorId> updated = new LinkedHashSet<>(residents);
        updated.remove(resident);
        return new Settlement(id, name, center, radiusBlocks, updated);
    }
}
