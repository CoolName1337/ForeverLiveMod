package foreverlive.modid.domain.agent;
/** Pure simulation state for one need. No Minecraft types or persistence concerns. */
public final class NeedState {
 private float value;
 private final float priority, threshold, decay;
 public NeedState(float priority,float threshold,float decay){this(priority,threshold,decay,100.0f);}
 public NeedState(float priority,float threshold,float decay,float value){
  this.priority=finiteNonNegative(priority);this.threshold=finiteNonNegative(threshold);
  this.decay=finiteNonNegative(decay);setValue(value);
 }
 public float getValue(){return value;} public float getPriority(){return priority;}
 public float getThreshold(){return threshold;} public float getDecay(){return decay;}
 public void setValue(float value){this.value=Float.isFinite(value)?Math.clamp(value,0.0f,100.0f):0.0f;}
 public float getScore(){float deficit=100.0f-value;return deficit<threshold?0.0f:deficit*priority;}
 private static float finiteNonNegative(float v){return Float.isFinite(v)?Math.max(0.0f,v):0.0f;}
}
