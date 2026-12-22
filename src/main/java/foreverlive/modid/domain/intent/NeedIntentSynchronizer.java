package foreverlive.modid.domain.intent;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.NeedId;
import foreverlive.modid.domain.agent.NeedState;

import java.util.List;
import java.util.Objects;

/**
 * Turns unmet needs into durable motivations without selecting or executing goals.
 * Activation and release thresholds intentionally differ to prevent motivational chatter.
 */
public final class NeedIntentSynchronizer {
    private static final long DEFAULT_LIFETIME = 24_000L;
    private static final float RELEASE_HYSTERESIS = 8.0f;
    private static final List<NeedId> TRACKED = List.of(
            NeedId.HUNGER, NeedId.THIRST, NeedId.SLEEP, NeedId.POOP,
            NeedId.SAFETY, NeedId.SOCIAL, NeedId.EXPLORE);

    public void synchronize(AgentState agent, long now) {
        Objects.requireNonNull(agent, "agent");
        agent.intents().expireAt(now);
        for (NeedId needId : TRACKED) {
            NeedState need = agent.getNeed(needId);
            if (need == null) continue;
            String kind = "need:" + needId.value();
            String outcome = "satisfy:" + needId.value();
            var existing = agent.intents().all().stream()
                    .filter(intent -> intent.kind().equals(kind) && intent.desiredOutcome().equals(outcome))
                    .filter(intent -> !intent.status().isTerminal())
                    .findFirst();
            float deficit = 100.0f - need.getValue();
            float releaseThreshold = Math.max(0.0f, need.getThreshold() - RELEASE_HYSTERESIS);
            boolean unmet = deficit >= (existing.isPresent() ? releaseThreshold : need.getThreshold());
            if (!unmet) {
                existing.ifPresent(intent -> agent.intents().transition(intent.id(), IntentStatus.COMPLETED, now));
            } else {
                // NeedState.getScore() deliberately returns zero below the activation threshold.
                // An already-active intent must still retain a smoothly declining motivation
                // while it traverses the hysteresis band.
                float motivation = Math.clamp(deficit * need.getPriority(), 0.0f, 100.0f);
                agent.intents().raise(Intent.create(agent.id(), kind, outcome,
                        "Unmet need " + needId.value(), motivation, now, now + DEFAULT_LIFETIME));
            }
        }
    }
}
