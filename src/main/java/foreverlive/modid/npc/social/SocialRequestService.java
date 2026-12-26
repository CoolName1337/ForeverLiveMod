package foreverlive.modid.npc.social;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.observability.SimulationEventType;
import foreverlive.modid.domain.social.RelationshipType;
import foreverlive.modid.domain.social.SocialRelation;
import foreverlive.modid.domain.social.SocialRequest;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.npc.observability.ServerSimulationObservability;
import net.minecraft.server.level.ServerLevel;

/**
 * Social-request policy at the encounter boundary. The world registry is not
 * globally visible: requests are disclosed only through completed in-person
 * conversations, and fulfilment always transfers real inventory resources.
 */
public final class SocialRequestService {
    private static final ResourceId BREAD = new ResourceId("minecraft:bread");
    private static final ResourceId POTION = new ResourceId("minecraft:potion");
    private static final long FOOD_RESERVE = 8L;
    private static final long WATER_RESERVE = 2L;
    private static final long REQUEST_LIFETIME = 6_000L;
    private static final float HELP_THRESHOLD = 65.0f;

    private SocialRequestService() { }

    public static SocialRequest ensureFoodRequest(NpcEntity requester, long now) {
        float hunger = requester.getNeedValue(NeedType.HUNGER);
        long desired = hunger >= 85.0f ? 2L : 1L;
        long carried = requester.resourceStore().snapshot().amountOf(BREAD);
        long missing = Math.max(0L, desired - carried);
        if (missing == 0L) return null;
        return ensureRequest(requester, SocialRequest.Kind.FOOD, BREAD, missing, now, "food");
    }

    public static SocialRequest ensureDrinkRequest(NpcEntity requester, long now) {
        if (requester.resourceStore().snapshot().amountOf(POTION) > 0L) return null;
        return ensureRequest(requester, SocialRequest.Kind.WATER, POTION, 1L, now, "water");
    }

    private static SocialRequest ensureRequest(NpcEntity requester, SocialRequest.Kind kind,
                                               ResourceId resource, long amount, long now, String label) {
        if (!(requester.level() instanceof ServerLevel level)) return null;
        var saved = SocialRequestSavedData.get(level.getServer());
        var existing = saved.board().all().stream()
                .filter(request -> request.authorId().equals(requester.actorId())
                        && request.kind() == kind && request.status() == SocialRequest.Status.OPEN)
                .findFirst().orElse(null);
        if (existing != null) return existing;
        SocialRequest request = SocialRequest.resource(
                requester.actorId(), kind, resource, amount, now, now + REQUEST_LIFETIME);
        request = saved.board().publish(request, now);
        saved.markChanged();
        ServerSimulationObservability.get(level).eventJournal().append(now, requester.actorId(),
                SimulationEventType.SOCIAL_REQUEST, label + " request published",
                "Asked known acquaintances for " + amount + " " + resource.value()
                        + "; the request is disclosed only through completed face-to-face conversations");
        return request;
    }

    /** Exchanges request knowledge only during a completed, visible in-person conversation. */
    public static void exchangeKnowledge(ServerLevel level, NpcEntity first, NpcEntity second) {
        if (first == null || second == null || first == second
                || first.distanceToSqr(second) > 16.0
                || !first.hasLineOfSight(second) || !second.hasLineOfSight(first)) return;
        var saved = SocialRequestSavedData.get(level.getServer());
        var board = saved.board();
        long now = level.getGameTime();
        boolean changed = false;
        for (SocialRequest request : board.all()) {
            if (!request.isOpenAt(now)) continue;
            boolean firstKnows = board.isKnownBy(request.id(), first.actorId());
            boolean secondKnows = board.isKnownBy(request.id(), second.actorId());
            if (firstKnows && !secondKnows) changed |= board.disclose(request.id(), second.actorId(), first.actorId(), now);
            else if (secondKnows && !firstKnows) changed |= board.disclose(request.id(), first.actorId(), second.actorId(), now);
        }
        if (changed) saved.markChanged();
    }

    public static boolean resolveFoodRequest(ServerLevel level, NpcEntity requester, NpcEntity listener) {
        return resolveRequest(level, requester, listener, SocialRequest.Kind.FOOD,
                NeedType.HUNGER, FOOD_RESERVE, "food");
    }

    public static boolean resolveDrinkRequest(ServerLevel level, NpcEntity requester, NpcEntity listener) {
        return resolveRequest(level, requester, listener, SocialRequest.Kind.WATER,
                NeedType.THIRST, WATER_RESERVE, "water");
    }

    private static boolean resolveRequest(ServerLevel level, NpcEntity requester, NpcEntity listener,
                                          SocialRequest.Kind kind, NeedType need, long reserve, String label) {
        if (requester == null || listener == null || requester == listener
                || !requester.isAlive() || !listener.isAlive()
                || requester.distanceToSqr(listener) > 16.0
                || !requester.hasLineOfSight(listener) || !listener.hasLineOfSight(requester)) return false;

        var saved = SocialRequestSavedData.get(level.getServer());
        long now = level.getGameTime();
        var request = saved.board().openBetween(requester.actorId(), listener.actorId(), now).stream()
                .filter(candidate -> candidate.kind() == kind)
                .findFirst().orElse(null);
        if (request == null) return false;

        long donorStock = listener.resourceStore().snapshot().amountOf(request.resourceId());
        long requesterStock = requester.resourceStore().snapshot().amountOf(request.resourceId());
        float trust = relation(level, listener, requester, RelationshipType.TRUST);
        float affection = relation(level, listener, requester, RelationshipType.AFFECTION);
        float familiarity = relation(level, listener, requester, RelationshipType.FAMILIARITY);
        float kinship = relation(level, listener, requester, RelationshipType.KINSHIP);
        boolean requesterNeedsHelp = requester.getNeedValue(need) >= HELP_THRESHOLD;
        long desiredStock = need == NeedType.HUNGER
                && requester.getNeedValue(NeedType.HUNGER) >= 85.0f ? 2L : 1L;
        long missing = Math.max(0L, desiredStock - requesterStock);
        long deliveryAmount = Math.min(request.amount(), missing);
        boolean willing = requesterNeedsHelp && deliveryAmount > 0L
                && donorStock - deliveryAmount >= reserve
                && (kinship > 0.0f || (familiarity > 0.0f && trust + affection >= 4.0f));

        if (!willing) {
            ServerSimulationObservability.get(level).eventJournal().append(now, listener.actorId(),
                    SimulationEventType.SOCIAL_REQUEST, label + " request declined",
                    "Declined " + requester.getNpcName() + "'s request; need, reserve or relationship threshold was not met. It remains available to other acquaintances.");
            return false;
        }

        var accepted = request.withAmount(deliveryAmount).accept(listener.actorId(), now);
        saved.board().update(accepted);
        saved.markChanged();

        ResourceBundle goods = ResourceBundle.of(java.util.Map.of(accepted.resourceId(), accepted.amount()));
        if (!listener.resourceStore().tryConsume(goods)) {
            saved.board().update(accepted.reopenAfterFailedDelivery(now));
            saved.markChanged();
            return false;
        }
        if (!requester.resourceStore().tryStore(goods)) {
            if (!listener.resourceStore().tryStore(goods)) {
                throw new IllegalStateException("Could not roll back donated resources after recipient inventory rejected delivery");
            }
            saved.board().update(accepted.reopenAfterFailedDelivery(now));
            saved.markChanged();
            ServerSimulationObservability.get(level).eventJournal().append(now, listener.actorId(),
                    SimulationEventType.SOCIAL_REQUEST, label + " delivery failed",
                    "Recipient inventory had no capacity; donor resources were restored");
            return false;
        }

        saved.board().update(accepted.deliver(now));
        saved.markChanged();
        ServerSocialInteractionAdapter.recordHelp(level, requester, listener);
        ServerSimulationObservability.get(level).eventJournal().append(now, listener.actorId(),
                SimulationEventType.SOCIAL_REQUEST, label + " request fulfilled",
                "Delivered " + accepted.amount() + " " + accepted.resourceId().value()
                        + " to " + requester.getNpcName() + " during a face-to-face conversation");
        return true;
    }

    private static float relation(ServerLevel level, NpcEntity observer, NpcEntity subject, RelationshipType type) {
        return RelationshipGraphSavedData.get(level.getServer()).graph()
                .find(observer.actorId(), subject.actorId(), type)
                .map(SocialRelation::strength).orElse(0.0f);
    }
}
