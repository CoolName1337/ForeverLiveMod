package foreverlive.modid.domain.agent;

/** Pure simulation state and evolution rules for one agent need. */
public final class NeedState {
    private float value;
    private final float priority;
    private final float threshold;
    private final float decayRate;
    private final boolean decaysOverTime;

    public NeedState(float priority, float threshold, float decayRate, boolean decaysOverTime) {
        this(priority, threshold, decayRate, decaysOverTime, 100.0f);
    }

    public NeedState(float priority, float threshold, float decayRate, boolean decaysOverTime, float value) {
        this.priority = finiteNonNegative(priority);
        this.threshold = finiteNonNegative(threshold);
        this.decayRate = finiteNonNegative(decayRate);
        this.decaysOverTime = decaysOverTime;
        setValue(value);
    }

    public float getValue() { return value; }
    public float getPriority() { return priority; }
    public float getThreshold() { return threshold; }
    public float getDecayRate() { return decayRate; }
    public boolean decaysOverTime() { return decaysOverTime; }

    public void setValue(float value) {
        this.value = Float.isFinite(value) ? Math.clamp(value, 0.0f, 100.0f) : 0.0f;
    }

    /** Advance this need by domain time units, independent of Minecraft ticks. */
    public void advance(float elapsedUnits) {
        if (!decaysOverTime || !Float.isFinite(elapsedUnits) || elapsedUnits <= 0.0f || decayRate == 0.0f) return;
        setValue(value - decayRate * elapsedUnits);
    }

    public float getScore() {
        float deficit = 100.0f - value;
        return deficit < threshold ? 0.0f : deficit * priority;
    }

    private static float finiteNonNegative(float value) {
        return Float.isFinite(value) ? Math.max(0.0f, value) : 0.0f;
    }
}
