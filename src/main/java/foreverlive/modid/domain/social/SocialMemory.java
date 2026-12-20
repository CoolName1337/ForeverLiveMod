package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayList;
import java.util.List;

/**
 * Bounded relationship memory for one actor.
 *
 * <p>Time is supplied by the caller in world ticks. This class intentionally
 * does not read Minecraft entities or system time, so it can later be moved
 * behind a domain repository without changing its relationship rules.</p>
 */
public class SocialMemory {
    private static final int MAX_RELATIONS = 20;
    private static final float NEUTRAL_TRUST = 50.0f;
    private static final float NEUTRAL_RESPECT = 50.0f;

    private final List<SocialEntry> relations = new ArrayList<>();

    /**
     * Records one interaction. Deltas are independently applied; a frightening
     * encounter need not imply dislike, and respect need not imply trust.
     */
    public void recordInteraction(ActorId targetId, float opinionDelta, float trustDelta,
                                  float fearDelta, float respectDelta, long gameTime) {
        if (targetId == null) {
            throw new IllegalArgumentException("targetId cannot be null");
        }

        int existingIndex = findIndex(targetId);
        SocialEntry previous = existingIndex >= 0 ? relations.get(existingIndex) : null;

        if (previous == null && relations.size() >= MAX_RELATIONS) {
            evictLeastSignificantRelation();
        }

        float opinion = (previous == null ? 0.0f : previous.getOpinion()) + finiteOrZero(opinionDelta);
        float trust = (previous == null ? NEUTRAL_TRUST : previous.getTrust()) + finiteOrZero(trustDelta);
        float fear = (previous == null ? 0.0f : previous.getFear()) + finiteOrZero(fearDelta);
        float respect = (previous == null ? NEUTRAL_RESPECT : previous.getRespect()) + finiteOrZero(respectDelta);

        SocialEntry updated = new SocialEntry(
                targetId, opinion, trust, fear, respect, Math.max(0L, gameTime)
        );

        if (existingIndex >= 0) {
            relations.set(existingIndex, updated);
        } else {
            relations.add(updated);
        }
    }

    /** Restores a bounded snapshot while keeping duplicate IDs deterministic. */
    public void restoreRelations(List<SocialEntry> savedRelations) {
        relations.clear();
        if (savedRelations == null) {
            return;
        }

        for (SocialEntry saved : savedRelations) {
            if (saved == null || saved.getTargetId() == null) {
                continue;
            }

            int existingIndex = findIndex(saved.getTargetId());
            if (existingIndex >= 0) {
                relations.set(existingIndex, saved);
            } else {
                if (relations.size() >= MAX_RELATIONS) {
                    evictLeastSignificantRelation();
                }
                relations.add(saved);
            }
        }
    }

    /** Compatibility helper for interactions that only affect overall opinion. */
    public void modifyOpinion(ActorId targetId, float delta, long gameTime) {
        recordInteraction(targetId, delta, 0.0f, 0.0f, 0.0f, gameTime);
    }

    public float getOpinion(ActorId targetId) {
        SocialEntry entry = find(targetId);
        return entry == null ? 0.0f : entry.getOpinion();
    }

    public float getTrust(ActorId targetId) {
        SocialEntry entry = find(targetId);
        return entry == null ? NEUTRAL_TRUST : entry.getTrust();
    }

    public float getFear(ActorId targetId) {
        SocialEntry entry = find(targetId);
        return entry == null ? 0.0f : entry.getFear();
    }

    public float getRespect(ActorId targetId) {
        SocialEntry entry = find(targetId);
        return entry == null ? NEUTRAL_RESPECT : entry.getRespect();
    }

    /** Immutable snapshot; callers cannot mutate this memory's collection or entries. */
    public List<SocialEntry> getRelations() {
        return List.copyOf(relations);
    }

    private SocialEntry find(ActorId targetId) {
        int index = findIndex(targetId);
        return index < 0 ? null : relations.get(index);
    }

    private int findIndex(ActorId targetId) {
        for (int i = 0; i < relations.size(); i++) {
            if (relations.get(i).getTargetId().equals(targetId)) {
                return i;
            }
        }
        return -1;
    }

    private void evictLeastSignificantRelation() {
        int weakestIndex = 0;
        for (int i = 1; i < relations.size(); i++) {
            SocialEntry candidate = relations.get(i);
            SocialEntry weakest = relations.get(weakestIndex);
            int significanceOrder = Float.compare(candidate.significance(), weakest.significance());
            if (significanceOrder < 0 || (significanceOrder == 0
                    && candidate.getLastInteractionTick() < weakest.getLastInteractionTick())) {
                weakestIndex = i;
            }
        }
        relations.remove(weakestIndex);
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }
}
