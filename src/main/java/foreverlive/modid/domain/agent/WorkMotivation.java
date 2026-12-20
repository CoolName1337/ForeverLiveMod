package foreverlive.modid.domain.agent;
/** Individual economic disposition, not a profession or assigned role. */
public record WorkMotivation(float needForIncome, float willingness) {
 public WorkMotivation {
  needForIncome = clamp(needForIncome);
  willingness = clamp(willingness);
 }
 /** Utility score for an available opportunity, bounded to [0, 100]. */
 public float score(float opportunityUtility) {
  return needForIncome * willingness * clamp(opportunityUtility) / 10_000.0f;
 }
 private static float clamp(float value) {
  return Float.isFinite(value) ? Math.clamp(value, 0.0f, 100.0f) : 0.0f;
 }
}
