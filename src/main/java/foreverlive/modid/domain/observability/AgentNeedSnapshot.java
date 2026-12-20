package foreverlive.modid.domain.observability;

/** Small immutable value snapshot of one need for diagnostics and UI queries. */
public record AgentNeedSnapshot(float value, float priority, float threshold) {
    public AgentNeedSnapshot {
        value = finite(value);
        priority = finite(priority);
        threshold = finite(threshold);
    }

    private static float finite(float value) {
        return Float.isFinite(value) ? Math.max(0.0f, value) : 0.0f;
    }
}
