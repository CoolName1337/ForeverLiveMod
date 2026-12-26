package foreverlive.modid.npc.persistence;
import foreverlive.modid.domain.intent.Intent;
import foreverlive.modid.domain.intent.IntentId;
import foreverlive.modid.domain.intent.IntentStatus;
import foreverlive.modid.domain.shared.ActorId;
/** Minecraft-independent value snapshot for one persisted intent. */
public record IntentPersistenceEntry(String id,String owner,String kind,String outcome,String reason,
 float motivation,long createdAt,long expiresAt,String status,long updatedAt) {
 public static IntentPersistenceEntry from(Intent intent) {
  return new IntentPersistenceEntry(intent.id().toString(),intent.ownerId().toString(),intent.kind(),
   intent.desiredOutcome(),intent.reason(),intent.motivation(),intent.createdAt(),intent.expiresAt(),
   intent.status().name(),intent.updatedAt());
 }
 public Intent toDomain() {
  return new Intent(IntentId.parse(id),ActorId.parse(owner),kind,outcome,reason,motivation,
   createdAt,expiresAt,IntentStatus.valueOf(status),updatedAt);
 }
}