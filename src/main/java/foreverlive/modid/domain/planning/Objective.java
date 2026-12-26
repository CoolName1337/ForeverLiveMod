package foreverlive.modid.domain.planning;
import foreverlive.modid.domain.intent.IntentId;
import foreverlive.modid.domain.shared.ActorId;
import java.util.Objects;
/** Agent-owned desired future state; never an executable command or public request. */
public record Objective(ObjectiveId id,ActorId ownerId,ObjectiveId parentId,IntentId sourceIntentId,String title,
 String desiredOutcome,String rationale,PlanningHorizon horizon,float priority,ObjectiveStatus status,
 long createdAt,long reviewAt,long updatedAt){
 public Objective{
  Objects.requireNonNull(id);Objects.requireNonNull(ownerId);
  title=required(title,"title");desiredOutcome=required(desiredOutcome,"desiredOutcome");
  rationale=Objects.requireNonNullElse(rationale,"").trim();Objects.requireNonNull(horizon);
  priority=Float.isFinite(priority)?Math.clamp(priority,0.0f,100.0f):0.0f;
  Objects.requireNonNull(status);createdAt=Math.max(0L,createdAt);reviewAt=Math.max(createdAt,reviewAt);updatedAt=Math.max(createdAt,updatedAt);
  if(id.equals(parentId))throw new IllegalArgumentException("Objective cannot parent itself");
 }
 public static Objective create(ActorId owner,ObjectiveId parent,String title,String outcome,String rationale,
   PlanningHorizon horizon,float priority,long now,long reviewAt){
  return create(owner,parent,null,title,outcome,rationale,horizon,priority,now,reviewAt);
 }
 public static Objective create(ActorId owner,ObjectiveId parent,IntentId sourceIntent,String title,String outcome,
   String rationale,PlanningHorizon horizon,float priority,long now,long reviewAt){
  return new Objective(ObjectiveId.create(),owner,parent,sourceIntent,title,outcome,rationale,horizon,priority,
   ObjectiveStatus.ACTIVE,now,reviewAt,now);
 }
 public boolean isReviewDue(long now){return !status.isTerminal()&&now>=reviewAt;}
 public Objective withStatus(ObjectiveStatus next,long now){
  if(status.isTerminal())throw new IllegalStateException("Terminal objective cannot transition");
  return new Objective(id,ownerId,parentId,sourceIntentId,title,desiredOutcome,rationale,horizon,priority,next,createdAt,reviewAt,now);
 }
 public Objective revise(String nextRationale,float nextPriority,long nextReviewAt,long now){
  if(status.isTerminal())throw new IllegalStateException("Terminal objective cannot be revised");
  return new Objective(id,ownerId,parentId,sourceIntentId,title,desiredOutcome,nextRationale,horizon,nextPriority,status,createdAt,nextReviewAt,now);
 }
 private static String required(String value,String name){Objects.requireNonNull(value,name);String v=value.trim();if(v.isEmpty())throw new IllegalArgumentException(name+" must not be blank");return v;}
}