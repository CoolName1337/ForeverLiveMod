package foreverlive.modid.npc.social;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.social.RelationshipType;
import foreverlive.modid.domain.social.SocialRelation;
import foreverlive.modid.domain.social.SocialRequest;
import foreverlive.modid.domain.observability.SimulationEventType;
import foreverlive.modid.npc.observability.ServerSimulationObservability;
import foreverlive.modid.entities.NpcEntity;
import net.minecraft.server.level.ServerLevel;

/** Social request policy at the encounter boundary; no NPC can inspect requests without meeting their author. */
public final class SocialRequestService {
    private static final ResourceId BREAD = new ResourceId("minecraft:bread");
    private static final long FOOD_RESERVE = 8L;

    private SocialRequestService() { }

    public static SocialRequest ensureFoodRequest(NpcEntity requester, long now) {
        if (!(requester.level() instanceof ServerLevel level)) return null;
        var saved = SocialRequestSavedData.get(level.getServer());
        var existing = saved.board().all().stream()
                .filter(request -> request.authorId().equals(requester.actorId())
                        && request.kind() == SocialRequest.Kind.FOOD
                        && request.status() == SocialRequest.Status.OPEN)
                .findFirst().orElse(null);
        if (existing != null) return existing;

        long carriedBread = requester.resourceStore().snapshot().amountOf(BREAD);
        if (carriedBread > 0L) return null;
        float hunger = requester.getNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.HUNGER);
        long amount = hunger >= 85.0f ? 2L : 1L;
        SocialRequest request = saved.board().publish(
                SocialRequest.food(requester.actorId(), BREAD, amount, now, now + 6_000L), now);
        saved.markChanged();
        ServerSimulationObservability.get(level).eventJournal().append(now, requester.actorId(),
                SimulationEventType.SOCIAL_REQUEST, "Food request published",
                "Asked known acquaintances for " + amount + " bread; the request is disclosed only through completed face-to-face conversations");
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
        if (requester == null || listener == null || requester == listener
                || !requester.isAlive() || !listener.isAlive()
                || requester.distanceToSqr(listener) > 16.0
                || !requester.hasLineOfSight(listener) || !listener.hasLineOfSight(requester)) return false;

        var saved = SocialRequestSavedData.get(level.getServer());
        long now = level.getGameTime();
        var request = saved.board().openBetween(requester.actorId(), listener.actorId(), now)
                .stream().filter(candidate -> candidate.kind() == SocialRequest.Kind.FOOD
                        && saved.board().isKnownBy(candidate.id(), listener.actorId()))
                .findFirst().orElse(null);
        if (request == null) return false;

        long stock = listener.resourceStore().snapshot().amountOf(request.resourceId());
        long requesterStock = requester.resourceStore().snapshot().amountOf(request.resourceId());
        float trust = relation(level, listener, requester, RelationshipType.TRUST);
        float affection = relation(level, listener, requester, RelationshipType.AFFECTION);
        float familiarity = relation(level, listener, requester, RelationshipType.FAMILIARITY);
        float kinship = relation(level, listener, requester, RelationshipType.KINSHIP);
        boolean requesterNeedsHelp = requester.getNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.HUNGER) >= 65.0f;
        boolean willing = requesterNeedsHelp && requesterStock < request.amount()
                && stock - request.amount() >= FOOD_RESERVE
                && (kinship > 0.0f || (familiarity > 0.0f && trust + affection >= 4.0f));

        if (!willing) {
            ServerSimulationObservability.get(level).eventJournal().append(now, listener.actorId(),
                    SimulationEventType.SOCIAL_REQUEST, "Food request declined",
                    "Declined " + requester.getNpcName() + "'s request; reserve or relationship threshold was not met. The request remains available to other acquaintances.");
            return false;
        }

        var accepted = request.accept(listener.actorId(), now);
        saved.board().update(accepted);
        saved.markChanged();

        ResourceBundle goods = ResourceBundle.of(java.util.Map.of(request.resourceId(), request.amount()));
        if (!listener.resourceStore().tryConsume(goods)) {
            saved.board().update(accepted.reopenAfterFailedDelivery(now));
            saved.markChanged();
            return false;
        }
        if (!requester.resourceStore().tryStore(goods)) {
            if (!listener.resourceStore().tryStore(goods)) {
                throw new IllegalStateException("Could not roll back bread after recipient inventory rejected delivery");
            }
            saved.board().update(accepted.reopenAfterFailedDelivery(now));
            saved.markChanged();
            ServerSimulationObservability.get(level).eventJournal().append(now, listener.actorId(),
                    SimulationEventType.SOCIAL_REQUEST, "Food delivery failed",
                    "Recipient inventory had no capacity; donor's bread was restored");
            return false;
        }

        saved.board().update(accepted.deliver(now));
        saved.markChanged();
        ServerSocialInteractionAdapter.recordHelp(level, requester, listener);
        ServerSimulationObservability.get(level).eventJournal().append(now, listener.actorId(),
                SimulationEventType.SOCIAL_REQUEST, "Food request fulfilled",
                "Delivered " + request.amount() + " bread to " + requester.getNpcName() + " during a face-to-face conversation");
        return true;
    }

    private static float relation(ServerLevel level, NpcEntity observer, NpcEntity subject, RelationshipType type) {
        return RelationshipGraphSavedData.get(level.getServer()).graph()
                .find(observer.actorId(), subject.actorId(), type)
                .map(SocialRelation::strength).orElse(0.0f);
    }
}
