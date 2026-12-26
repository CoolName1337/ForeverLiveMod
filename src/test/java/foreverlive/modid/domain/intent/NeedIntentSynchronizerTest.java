package foreverlive.modid.domain.intent;

import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.NeedId;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NeedIntentSynchronizerTest {
    @Test void repeatedUnmetNeedRefreshesOneIntent() {
        AgentState agent = agent();
        NeedIntentSynchronizer synchronizer = new NeedIntentSynchronizer();
        synchronizer.synchronize(agent, 10);
        Intent first = agent.intents().all().getFirst();
        synchronizer.synchronize(agent, 20);
        assertEquals(1, agent.intents().all().size());
        assertEquals(first.id(), agent.intents().all().getFirst().id());
        assertEquals(20, agent.intents().all().getFirst().updatedAt());
    }

    @Test void activeIntentUsesLowerReleaseThresholdAndSmoothMotivation() {
        AgentState agent = agent();
        NeedIntentSynchronizer synchronizer = new NeedIntentSynchronizer();
        synchronizer.synchronize(agent, 10);
        Intent intent = agent.intents().all().getFirst();

        agent.getNeed(NeedId.HUNGER).setValue(65); // deficit 35: below activation, above release
        synchronizer.synchronize(agent, 20);
        Intent refreshed = agent.intents().find(intent.id()).orElseThrow();
        assertEquals(IntentStatus.ACTIVE, refreshed.status());
        assertEquals(35.0f, refreshed.motivation());

        agent.getNeed(NeedId.HUNGER).setValue(69); // deficit 31: below release
        synchronizer.synchronize(agent, 30);
        assertEquals(IntentStatus.COMPLETED, agent.intents().find(intent.id()).orElseThrow().status());
    }

    @Test void satisfyingNeedCompletesIntentAndLaterRecurrenceCreatesNewOne() {
        AgentState agent = agent();
        NeedIntentSynchronizer synchronizer = new NeedIntentSynchronizer();
        synchronizer.synchronize(agent, 10);
        Intent first = agent.intents().all().getFirst();
        agent.getNeed(NeedId.HUNGER).setValue(100);
        synchronizer.synchronize(agent, 20);
        assertEquals(IntentStatus.COMPLETED, agent.intents().find(first.id()).orElseThrow().status());
        agent.getNeed(NeedId.HUNGER).setValue(20);
        synchronizer.synchronize(agent, 30);
        assertEquals(2, agent.intents().all().size());
        assertNotEquals(first.id(), agent.intents().active().getFirst().id());
    }

    @Test void expiredIntentCanBeRaisedAgainWhileNeedRemainsUnmet() {
        AgentState agent = agent();
        NeedIntentSynchronizer synchronizer = new NeedIntentSynchronizer();
        synchronizer.synchronize(agent, 10);
        Intent first = agent.intents().all().getFirst();
        synchronizer.synchronize(agent, 24_010);
        assertEquals(IntentStatus.EXPIRED, agent.intents().find(first.id()).orElseThrow().status());
        assertEquals(2, agent.intents().all().size());
        assertEquals(1, agent.intents().active().size());
    }

    private static AgentState agent() {
        AgentState agent = new AgentState(ActorId.random());
        agent.configureNeed(NeedId.HUNGER, new NeedState(1, 40, 0, false, 20));
        return agent;
    }
}
