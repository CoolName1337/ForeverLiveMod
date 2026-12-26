package foreverlive.modid.npc.social;

import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.SocialInteractionEvent;
import foreverlive.modid.domain.observability.SimulationEventType;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.observability.ServerSimulationObservability;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.Objects;

/** Translates confirmed Minecraft interactions into persistent domain social events. */
public final class ServerSocialInteractionAdapter {
    private ServerSocialInteractionAdapter() { }

    public static void recordAttack(ServerLevel level, NpcEntity victim, Entity attacker) {
        recordInteraction(level, victim, attacker, SocialInteractionEvent.Kind.ATTACKED);
    }

    public static void recordMeeting(ServerLevel level, Entity observer, Entity subject) {
        recordInteraction(level, observer, subject, SocialInteractionEvent.Kind.MET);
    }

    public static void recordConversation(ServerLevel level, Entity observer, Entity subject) {
        recordInteraction(level, observer, subject, SocialInteractionEvent.Kind.TALKED);
    }

    public static void recordHelp(ServerLevel level, Entity recipient, Entity helper) {
        recordInteraction(level, recipient, helper, SocialInteractionEvent.Kind.HELPED);
    }

    public static void recordCooperation(ServerLevel level, Entity observer, Entity partner) {
        recordInteraction(level, observer, partner, SocialInteractionEvent.Kind.COOPERATED);
    }

    public static void recordTrade(ServerLevel level, Entity observer, Entity trader) {
        recordInteraction(level, observer, trader, SocialInteractionEvent.Kind.TRADED);
    }

    /** Observer is the actor who witnessed or benefited from the subject's action. */
    public static void recordInteraction(
            ServerLevel level, Entity observer, Entity subject, SocialInteractionEvent.Kind kind) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(observer, "observer");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(kind, "kind");
        if (observer == subject) return;

        ActorId observerId = actorId(observer);
        ActorId subjectId = actorId(subject);
        if (observerId.equals(subjectId)) return;

        RelationshipGraphSavedData.get(level.getServer()).record(new SocialInteractionEvent(
                observerId, subjectId, kind, level.getGameTime()));
        ServerSimulationObservability.get(level).eventJournal().append(
                level.getGameTime(), observerId, SimulationEventType.SOCIAL_INTERACTION,
                kind.name(), "Observed " + kind.name().toLowerCase() + " with actor " + subjectId);
    }

    private static ActorId actorId(Entity entity) {
        return entity instanceof NpcEntity npc ? npc.actorId() : ActorId.fromUuid(entity.getUUID());
    }
}
