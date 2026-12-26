package foreverlive.modid.domain.planning;

import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Bounded, per-agent estimate of observed net resource depletion. */
public final class ResourceConsumptionTracker {
    private static final int MAX_RESOURCES = 64;
    private static final double SMOOTHING = 0.35;
    private final Map<ResourceId, Sample> samples = new LinkedHashMap<>();

    public void observe(ResourceSnapshot snapshot, long now) {
        Objects.requireNonNull(snapshot, "snapshot");
        if (now < 0L) throw new IllegalArgumentException("now must not be negative");
        for (var entry : snapshot.contents().amounts().entrySet()) {
            ResourceId id = entry.getKey();
            long amount = entry.getValue();
            Sample previous = samples.get(id);
            if (previous == null) {
                if (samples.size() >= MAX_RESOURCES) continue;
                samples.put(id, new Sample(amount, now, 0.0, 0));
                continue;
            }
            long elapsed = now - previous.observedAt;
            if (elapsed <= 0L) continue;
            double rate = previous.rate;
            int observations = previous.observations;
            if (amount < previous.amount) {
                double observedRate = (double) (previous.amount - amount) / elapsed;
                rate = observations == 0 ? observedRate
                        : rate * (1.0 - SMOOTHING) + observedRate * SMOOTHING;
                observations = Math.min(255, observations + 1);
            } else if (amount > previous.amount) {
                // Production/restocking is not consumption; soften the old estimate.
                rate *= 0.75;
            }
            samples.put(id, new Sample(amount, now, rate, observations));
        }
        // Missing resources are treated as zero so a later restock does not look like consumption.
        for (var entry : samples.entrySet()) {
            if (!snapshot.contents().amounts().containsKey(entry.getKey())) {
                Sample previous = entry.getValue();
                long elapsed = now - previous.observedAt;
                if (elapsed > 0L) {
                    double observedRate = (double) previous.amount / elapsed;
                    double rate = previous.observations == 0 ? observedRate
                            : previous.rate * (1.0 - SMOOTHING) + observedRate * SMOOTHING;
                    entry.setValue(new Sample(0L, now, rate, Math.min(255, previous.observations + 1)));
                }
            }
        }
    }

    public Estimate estimate(ResourceId id) {
        Sample sample = samples.get(Objects.requireNonNull(id));
        return sample == null ? new Estimate(0.0, 0) : new Estimate(sample.rate, sample.observations);
    }

    public record Estimate(double unitsPerTick, int observations) {
        public Estimate {
            if (!Double.isFinite(unitsPerTick) || unitsPerTick < 0.0 || observations < 0)
                throw new IllegalArgumentException("Invalid consumption estimate");
        }
        public double confidence() { return Math.min(1.0, observations / 4.0); }
    }

    private record Sample(long amount, long observedAt, double rate, int observations) {}
}
