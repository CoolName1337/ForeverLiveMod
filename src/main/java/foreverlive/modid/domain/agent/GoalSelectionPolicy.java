package foreverlive.modid.domain.agent;

/** Pure goal arbitration policy shared by online and offline simulation. */
public final class GoalSelectionPolicy {
    private static final float SWITCH_HYSTERESIS = 1.15f;

    private GoalSelectionPolicy() { }

    public static boolean shouldReplace(float candidateScore, float currentScore, boolean currentIsIdle) {
        if (!Float.isFinite(candidateScore) || candidateScore <= 0.0f) return false;
        if (!Float.isFinite(currentScore) || currentScore < 0.0f) currentScore = 0.0f;
        float threshold = currentIsIdle ? 1.0f : SWITCH_HYSTERESIS;
        return candidateScore > currentScore * threshold;
    }
}
