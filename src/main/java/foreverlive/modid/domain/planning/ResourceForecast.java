package foreverlive.modid.domain.planning;

import foreverlive.modid.domain.economy.resource.ResourceId;
import java.util.Map;
import java.util.Objects;

/** Immutable projection of an agent's currently observed resource stocks. */
public record ResourceForecast(long sourceRevision, long observedAt, long horizonTicks,
                               Map<ResourceId, Entry> resources) {
    public ResourceForecast {
        if (sourceRevision < 0L || observedAt < 0L || horizonTicks < 0L)
            throw new IllegalArgumentException("Forecast times and revision must not be negative");
        resources = Map.copyOf(Objects.requireNonNull(resources));
    }

    public Entry forResource(ResourceId id) {
        return resources.getOrDefault(Objects.requireNonNull(id), new Entry(0L, 0L, 0.0, 0, 0.0));
    }

    public record Entry(long currentStock, long projectedStock, double unitsConsumedPerTick,
                        int observations, double confidence) {
        public Entry {
            if (currentStock < 0L || projectedStock < 0L || !Double.isFinite(unitsConsumedPerTick)
                    || unitsConsumedPerTick < 0.0 || observations < 0
                    || !Double.isFinite(confidence) || confidence < 0.0 || confidence > 1.0)
                throw new IllegalArgumentException("Invalid resource forecast entry");
        }
    }
}
