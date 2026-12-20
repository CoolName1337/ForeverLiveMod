package foreverlive.modid.npc.social;

import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.SocialInteractionEvent;
import foreverlive.modid.entities.NpcEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.Objects;

/** Translates Minecraft combat outcomes into persistent domain social events. */
public final class ServerSocialInteractionAdapter {
    private ServerSocialInteractionAdapter() { }

    public static void recordAttack(ServerLevel level, NpcEntity victim, Entity attacker) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(victim, "victim");
        Objects.requireNonNull(attacker, "attacker");
        // Record the event even when this hit is lethal; the social fact outlives the Entity.
        if (victim == attacker) return;

        ActorId observer = victim.actorId();
        ActorId subject = attacker instanceof NpcEntity npc
                ? npc.actorId()
                : ActorId.fromUuid(attacker.getUUID());
        if (observer.equals(subject)) return;

        RelationshipGraphSavedData.get(level.getServer()).record(new SocialInteractionEvent(
                observer, subject, SocialInteractionEvent.Kind.ATTACKED, level.getGameTime()));
    }
}
