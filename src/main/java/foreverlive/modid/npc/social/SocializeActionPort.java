package foreverlive.modid.npc.social;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.social.RelationshipType;
import foreverlive.modid.domain.social.SocialInteractionEvent;
import foreverlive.modid.domain.social.SocialRelation;
import foreverlive.modid.entities.NpcEntity;
import net.minecraft.server.level.ServerLevel;

import java.util.Comparator;
import java.util.Objects;

/**
 * A small, observable social encounter: approach a suitable NPC, face them,
 * spend time nearby, then persist the conversation as directed social facts.
 * Vanilla navigation owns movement; the adapter owns only interaction timing.
 */
public final class SocializeActionPort implements AgentActionPort {
    private static final double SEARCH_RADIUS = 20.0;
    private static final double TALK_DISTANCE_SQUARED = 16.0;
    private static final long TIMEOUT_TICKS = 600L;
    private static final int CONVERSATION_TICKS = 80;
    private static final int MAX_REPLANS = 3;
    private static final long REPEAT_PARTNER_COOLDOWN = 1_200L;

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private AgentAction activeAction;
    private NpcEntity target;
    private long startedAt;
    private int conversationTicks;
    private int replans;

    public SocializeActionPort(NpcEntity npc, AgentActionDispatcher dispatcher) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null
                && ActionType.SOCIALIZE.equals(action.type())
                && npc.actorId().equals(action.actorId())
                && activeAction == null
                && npc.isAlive()
                && npc.level() instanceof ServerLevel
                && findTarget() != null;
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("No suitable social partner is nearby");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        conversationTicks = 0;
        replans = 0;
        target = findTarget();
        if (target == null || (npc.distanceToSqr(target) > TALK_DISTANCE_SQUARED
                && !npc.getNavigation().moveTo(target, 1.0))) {
            clear();
            throw new IllegalStateException("Could not approach the selected social partner");
        }
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        long now = npc.level().getGameTime();
        if (!npc.isAlive() || target == null || !target.isAlive() || target.level() != npc.level()) {
            dispatcher.fail(action, now, "Social partner is no longer available");
            return;
        }
        if (now - startedAt >= TIMEOUT_TICKS) {
            dispatcher.fail(action, now, "Social encounter exceeded its time budget");
            return;
        }

        boolean inRange = npc.distanceToSqr(target) <= TALK_DISTANCE_SQUARED;
        boolean mutuallyVisible = npc.hasLineOfSight(target) && target.hasLineOfSight(npc);
        if (!inRange || !mutuallyVisible) {
            conversationTicks = 0;
            if (npc.getNavigation().isDone()) {
                if (replans++ >= MAX_REPLANS || !npc.getNavigation().moveTo(target, 1.0)) {
                    dispatcher.fail(action, now, "Could not reach a visible conversation distance");
                }
            }
            return;
        }

        npc.getNavigation().stop();
        npc.getLookControl().setLookAt(target, 10.0f, 10.0f);
        target.getLookControl().setLookAt(npc, 10.0f, 10.0f);
        conversationTicks++;

        if (conversationTicks >= CONVERSATION_TICKS) {
            ServerLevel level = (ServerLevel) npc.level();
            ServerSocialInteractionAdapter.recordConversation(level, npc, target);
            ServerSocialInteractionAdapter.recordConversation(level, target, npc);
            SocialRequestService.exchangeKnowledge(level, npc, target);
            SocialRequestService.resolveFoodRequest(level, npc, target);
            SocialRequestService.resolveFoodRequest(level, target, npc);
            SocialRequestService.resolveDrinkRequest(level, npc, target);
            SocialRequestService.resolveDrinkRequest(level, target, npc);
            npc.setNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.SOCIAL, 100.0f);
            dispatcher.complete(action, now, "Completed a conversation with " + target.getNpcName());
            clear();
        }
    }

    private NpcEntity findTarget() {
        if (!(npc.level() instanceof ServerLevel serverLevel)) return null;
        var socialData = RelationshipGraphSavedData.get(serverLevel.getServer());
        var graph = socialData.graph();
        long now = serverLevel.getGameTime();
        return npc.level().getEntitiesOfClass(
                        NpcEntity.class,
                        npc.getBoundingBox().inflate(SEARCH_RADIUS),
                        candidate -> candidate != npc && candidate.isAlive()
                                && (!candidate.hasRunningAction() || candidate.isIdleActionRunning())
                                && isSociallySafe(candidate, graph))
                .stream()
                .min(Comparator.comparingDouble(candidate ->
                        -partnerScore(candidate, graph, socialData.history(), now)))
                .orElse(null);
    }

    /**
     * Prefer safe, mutually positive and not recently repeated encounters.
     * Distance is only a tie-breaker; the nearest NPC is not automatically
     * the most socially relevant partner.
     */
    private double partnerScore(NpcEntity candidate,
                                foreverlive.modid.domain.social.RelationshipGraph graph,
                                foreverlive.modid.domain.social.SocialHistory history,
                                long now) {
        double score = 0.0;
        score += strength(graph, npc, candidate, RelationshipType.FAMILIARITY) * 0.2;
        score += strength(graph, npc, candidate, RelationshipType.TRUST) * 0.7;
        score += strength(graph, npc, candidate, RelationshipType.AFFECTION);
        score += strength(graph, npc, candidate, RelationshipType.RESPECT) * 0.5;
        score -= strength(graph, npc, candidate, RelationshipType.FEAR);
        score -= strength(graph, npc, candidate, RelationshipType.HOSTILITY) * 1.5;
        score -= strength(graph, npc, candidate, RelationshipType.RIVALRY) * 0.5;

        score += strength(graph, candidate, npc, RelationshipType.TRUST) * 0.35;
        score += strength(graph, candidate, npc, RelationshipType.AFFECTION) * 0.5;
        score -= strength(graph, candidate, npc, RelationshipType.FEAR) * 0.5;
        score -= strength(graph, candidate, npc, RelationshipType.HOSTILITY);

        if (history.interactedRecently(npc.actorId(), candidate.actorId(),
                SocialInteractionEvent.Kind.TALKED, now, REPEAT_PARTNER_COOLDOWN)) {
            score -= 80.0;
        } else {
            score += 10.0;
        }
        score -= npc.distanceToSqr(candidate) * 0.02;
        return score;
    }

    private static float strength(
            foreverlive.modid.domain.social.RelationshipGraph graph,
            NpcEntity observer, NpcEntity subject, RelationshipType type) {
        return graph.find(observer.actorId(), subject.actorId(), type)
                .map(SocialRelation::strength).orElse(0.0f);
    }

    private boolean isSociallySafe(NpcEntity candidate,
            foreverlive.modid.domain.social.RelationshipGraph graph) {
        float hostility = strength(graph, npc, candidate, RelationshipType.HOSTILITY);
        float fear = strength(graph, npc, candidate, RelationshipType.FEAR);
        float reciprocalHostility = strength(graph, candidate, npc, RelationshipType.HOSTILITY);
        float reciprocalFear = strength(graph, candidate, npc, RelationshipType.FEAR);
        return hostility < 40.0f && fear < 60.0f
                && reciprocalHostility < 40.0f && reciprocalFear < 60.0f;
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction != action) return;
        npc.getNavigation().stop();
        clear();
    }

    private void clear() {
        activeAction = null;
        target = null;
        conversationTicks = 0;
        replans = 0;
    }
}
