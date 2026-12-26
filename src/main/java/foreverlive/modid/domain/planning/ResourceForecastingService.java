package foreverlive.modid.domain.planning;

import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import java.util.LinkedHashMap;
import java.util.Objects;

/** Cheap linear forecasting; bounded by the number of resource types in one inventory. */
public final class ResourceForecastingService {
    public ResourceForecast forecast(ResourceSnapshot current, ResourceConsumptionTracker history,
                                     long now, long horizonTicks) {
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(history, "history");
        if (now < 0L || horizonTicks < 0L) throw new IllegalArgumentException("Times must not be negative");
        history.observe(current, now);
        var result = new LinkedHashMap<foreverlive.modid.domain.economy.resource.ResourceId,
                ResourceForecast.Entry>();
        current.contents().amounts().forEach((id, amount) -> {
            var estimate = history.estimate(id);
            double projectedUse = estimate.unitsPerTick() * horizonTicks;
            long projected = projectedUse >= amount ? 0L : amount - (long) Math.ceil(projectedUse);
            result.put(id, new ResourceForecast.Entry(amount, projected, estimate.unitsPerTick(),
                    estimate.observations(), estimate.confidence()));
        });
        return new ResourceForecast(current.revision(), now, horizonTicks, result);
    }
}
