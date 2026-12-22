package foreverlive.modid.npc.persistence;
import foreverlive.modid.domain.planning.*;
import foreverlive.modid.domain.intent.IntentId;
import foreverlive.modid.domain.shared.ActorId;
/** Minecraft-independent snapshot of an objective. */
public record ObjectivePersistenceEntry(String id,String owner,String parent,String sourceIntent,String title,
 String desiredOutcome,String rationale,String horizon,float priority,String status,long createdAt,long reviewAt,long updatedAt){
 public static ObjectivePersistenceEntry from(Objective o){return new ObjectivePersistenceEntry(o.id().toString(),o.ownerId().toString(),
  o.parentId()==null?"":o.parentId().toString(),o.sourceIntentId()==null?"":o.sourceIntentId().toString(),
  o.title(),o.desiredOutcome(),o.rationale(),o.horizon().name(),o.priority(),o.status().name(),
  o.createdAt(),o.reviewAt(),o.updatedAt());}
 public Objective toDomain(){return new Objective(ObjectiveId.parse(id),ActorId.parse(owner),
  parent==null||parent.isBlank()?null:ObjectiveId.parse(parent),
  sourceIntent==null||sourceIntent.isBlank()?null:IntentId.parse(sourceIntent),
  title,desiredOutcome,rationale,PlanningHorizon.valueOf(horizon),priority,ObjectiveStatus.valueOf(status),
  createdAt,reviewAt,updatedAt);}
}