package foreverlive.modid.S2C;

import foreverlive.modid.domain.observability.*;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.domain.planning.PlanStepStatus;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Bounded, Minecraft-facing DTOs for the read-only simulation dashboard. */
public record ObservabilityPayload(boolean fullSnapshot, long cursor,
                                   List<AgentData> agents, List<EventData> events)
        implements CustomPacketPayload {
    private static final int MAX_AGENTS = 64;
    private static final int MAX_EVENTS = 64;
    private static final int MAX_NEEDS = 16;
    private static final int MAX_CANDIDATES = 16;
    private static final int MAX_RESOURCES = 32;
    private static final int MAX_TEXT = 128;

    public static final Type<ObservabilityPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("forever_live", "observability"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ObservabilityPayload> CODEC =
            StreamCodec.of((buf, value) -> {
                buf.writeBoolean(value.fullSnapshot());
                buf.writeLong(value.cursor());
                writeList(buf, value.agents(), MAX_AGENTS, AgentData.CODEC);
                writeList(buf, value.events(), MAX_EVENTS, EventData.CODEC);
            }, buf -> new ObservabilityPayload(
                    buf.readBoolean(), buf.readLong(),
                    readList(buf, MAX_AGENTS, AgentData.CODEC),
                    readList(buf, MAX_EVENTS, EventData.CODEC)));

    public ObservabilityPayload {
        agents = List.copyOf(agents);
        events = List.copyOf(events);
        if (agents.size() > MAX_AGENTS || events.size() > MAX_EVENTS)
            throw new IllegalArgumentException("Observability payload exceeds limits");
    }

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }

    public record NeedData(String id, float value, float priority, float threshold) {
        static final StreamCodec<RegistryFriendlyByteBuf, NeedData> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(shortText(v.id()), MAX_TEXT); b.writeFloat(v.value()); b.writeFloat(v.priority()); b.writeFloat(v.threshold()); },
                b -> new NeedData(b.readUtf(MAX_TEXT), b.readFloat(), b.readFloat(), b.readFloat()));
    }

    public record CandidateData(String goal, String scorer, float score, boolean selected, String explanation) {
        static final StreamCodec<RegistryFriendlyByteBuf, CandidateData> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(shortText(v.goal()), MAX_TEXT); b.writeUtf(shortText(v.scorer()), MAX_TEXT); b.writeFloat(v.score()); b.writeBoolean(v.selected()); b.writeUtf(shortText(v.explanation()), MAX_TEXT); },
                b -> new CandidateData(b.readUtf(MAX_TEXT), b.readUtf(MAX_TEXT), b.readFloat(), b.readBoolean(), b.readUtf(MAX_TEXT)));
    }

    public record DecisionData(long gameTime, String incumbent, String preferred, String activeAfter,
                               float preferredScore, float incumbentScore, String outcome,
                               String explanation, List<CandidateData> candidates) {
        static final StreamCodec<RegistryFriendlyByteBuf, DecisionData> CODEC = StreamCodec.of(
                (b, v) -> {
                    b.writeLong(v.gameTime()); b.writeUtf(shortText(v.incumbent()), MAX_TEXT); b.writeUtf(shortText(v.preferred()), MAX_TEXT);
                    b.writeUtf(shortText(v.activeAfter()), MAX_TEXT); b.writeFloat(v.preferredScore()); b.writeFloat(v.incumbentScore());
                    b.writeUtf(shortText(v.outcome()), MAX_TEXT); b.writeUtf(shortText(v.explanation()), MAX_TEXT);
                    writeList(b, v.candidates(), MAX_CANDIDATES, CandidateData.CODEC);
                },
                b -> new DecisionData(b.readLong(), b.readUtf(MAX_TEXT), b.readUtf(MAX_TEXT), b.readUtf(MAX_TEXT),
                        b.readFloat(), b.readFloat(), b.readUtf(MAX_TEXT), b.readUtf(MAX_TEXT),
                        readList(b, MAX_CANDIDATES, CandidateData.CODEC)));
    }

    public record ResourceData(String id, long amount) {
        static final StreamCodec<RegistryFriendlyByteBuf, ResourceData> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(shortText(v.id()), MAX_TEXT); b.writeLong(v.amount()); },
                b -> new ResourceData(b.readUtf(MAX_TEXT), b.readLong()));
    }

    public record PlanningData(int activeIntents, int activeObjectives, int activePlans,
                                int readySteps, int inProgressSteps, int evaluatedPlans, int feasiblePlans) {
        static final StreamCodec<RegistryFriendlyByteBuf, PlanningData> CODEC = StreamCodec.of(
                (b, v) -> {
                    b.writeVarInt(v.activeIntents()); b.writeVarInt(v.activeObjectives());
                    b.writeVarInt(v.activePlans()); b.writeVarInt(v.readySteps());
                    b.writeVarInt(v.inProgressSteps()); b.writeVarInt(v.evaluatedPlans());
                    b.writeVarInt(v.feasiblePlans());
                },
                b -> new PlanningData(b.readVarInt(), b.readVarInt(), b.readVarInt(),
                        b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()));

        public PlanningData {
            if (activeIntents < 0 || activeObjectives < 0 || activePlans < 0
                    || readySteps < 0 || inProgressSteps < 0 || evaluatedPlans < 0
                    || feasiblePlans < 0 || feasiblePlans > evaluatedPlans) {
                throw new IllegalArgumentException("Invalid planning metrics");
            }
        }

        public static PlanningData empty() { return new PlanningData(0, 0, 0, 0, 0, 0, 0); }
    }

    public record AgentData(String actorId, String name, String activeGoal, long observedAt,
                            List<NeedData> needs, DecisionData decision, long resourceRevision,
                            List<ResourceData> resources, PlanningData planning) {
        static final StreamCodec<RegistryFriendlyByteBuf, AgentData> CODEC = StreamCodec.of(
                (b, v) -> {
                    b.writeUtf(shortText(v.actorId()), MAX_TEXT); b.writeUtf(shortText(v.name()), MAX_TEXT);
                    b.writeUtf(shortText(v.activeGoal()), MAX_TEXT); b.writeLong(v.observedAt());
                    writeList(b, v.needs(), MAX_NEEDS, NeedData.CODEC);
                    b.writeBoolean(v.decision() != null);
                    if (v.decision() != null) DecisionData.CODEC.encode(b, v.decision());
                    b.writeLong(v.resourceRevision());
                    writeList(b, v.resources(), MAX_RESOURCES, ResourceData.CODEC);
                    PlanningData.CODEC.encode(b, v.planning());
                },
                b -> {
                    String actorId = b.readUtf(MAX_TEXT), name = b.readUtf(MAX_TEXT);
                    String goal = b.readUtf(MAX_TEXT); long observed = b.readLong();
                    List<NeedData> needs = readList(b, MAX_NEEDS, NeedData.CODEC);
                    DecisionData decision = b.readBoolean() ? DecisionData.CODEC.decode(b) : null;
                    long revision = b.readLong();
                    List<ResourceData> resources = readList(b, MAX_RESOURCES, ResourceData.CODEC);
                    PlanningData planning = PlanningData.CODEC.decode(b);
                    return new AgentData(actorId, name, goal, observed, needs, decision, revision, resources, planning);
                });
        public AgentData {
            needs = List.copyOf(needs);
            resources = List.copyOf(resources);
            planning = planning == null ? PlanningData.empty() : planning;
        }

        public AgentData(String actorId, String name, String activeGoal, long observedAt,
                         List<NeedData> needs, DecisionData decision, long resourceRevision,
                         List<ResourceData> resources) {
            this(actorId, name, activeGoal, observedAt, needs, decision, resourceRevision,
                    resources, PlanningData.empty());
        }
    }

    public record EventData(long sequence, long gameTime, String actorId, String type,
                            String subject, String summary) {
        static final StreamCodec<RegistryFriendlyByteBuf, EventData> CODEC = StreamCodec.of(
                (b, v) -> { b.writeLong(v.sequence()); b.writeLong(v.gameTime()); b.writeUtf(shortText(v.actorId()), MAX_TEXT); b.writeUtf(shortText(v.type()), MAX_TEXT); b.writeUtf(shortText(v.subject()), MAX_TEXT); b.writeUtf(shortText(v.summary()), MAX_TEXT); },
                b -> new EventData(b.readLong(), b.readLong(), b.readUtf(MAX_TEXT), b.readUtf(MAX_TEXT), b.readUtf(MAX_TEXT), b.readUtf(MAX_TEXT)));
    }

    public static AgentData from(AgentSimulationSnapshot snapshot) {
        List<NeedData> needs = snapshot.needs().entrySet().stream()
                .limit(MAX_NEEDS)
                .map(e -> new NeedData(e.getKey().value(), e.getValue().value(),
                        e.getValue().priority(), e.getValue().threshold())).toList();
        DecisionData decision = null;
        if (snapshot.latestDecision() != null) {
            var trace = snapshot.latestDecision();
            List<CandidateData> candidates = trace.candidates().stream().limit(MAX_CANDIDATES)
                    .map(c -> new CandidateData(c.goalId().value(), c.scorerId(), c.score(),
                            c.selected(), c.explanation())).toList();
            decision = new DecisionData(trace.gameTime(), trace.incumbentGoal().value(),
                    trace.preferredGoal().value(), trace.activeGoalAfterDecision().value(),
                    trace.preferredScore(), trace.incumbentScore(), trace.outcome().name(),
                    trace.explanation(), candidates);
        }
        List<ResourceData> resources = snapshot.resources().map(r -> r.contents().amounts().entrySet()
                .stream().limit(MAX_RESOURCES)
                .map(e -> new ResourceData(e.getKey().value(), e.getValue())).toList()).orElse(List.of());
        return new AgentData(snapshot.actorId().toString(), snapshot.displayName(),
                snapshot.activeGoal().value(), snapshot.observedAtGameTime(), needs, decision,
                snapshot.resources().map(r -> r.revision()).orElse(-1L), resources);
    }

    /** Adds live domain planning metrics without exposing mutable agent aggregates to the client. */
    public static AgentData from(AgentSimulationSnapshot snapshot, NpcEntity npc) {
        AgentData base = from(snapshot);
        if (npc == null) return base;
        var state = npc.agentState();
        var plans = state.plans().all().stream().filter(plan -> !plan.status().isTerminal()).toList();
        int ready = plans.stream().mapToInt(plan -> plan.readySteps().size()).sum();
        int inProgress = plans.stream().flatMap(plan -> plan.steps().stream())
                .mapToInt(step -> step.status() == PlanStepStatus.IN_PROGRESS ? 1 : 0).sum();
        var evaluations = npc.brain.getLastPlanEvaluations();
        int feasible = (int) evaluations.values().stream().filter(evaluation -> evaluation.resourceFeasible()).count();
        PlanningData planning = new PlanningData(state.intents().active().size(),
                state.objectives().active().size(), plans.size(), ready, inProgress,
                evaluations.size(), feasible);
        return new AgentData(base.actorId(), base.name(), base.activeGoal(), base.observedAt(),
                base.needs(), base.decision(), base.resourceRevision(), base.resources(), planning);
    }

    public static EventData from(SimulationEvent event) {
        return new EventData(event.sequence(), event.gameTime(), event.actorId().toString(),
                event.type().name(), event.subject(), event.summary());
    }

    private static String shortText(String value) {
        if (value == null) return "";
        return value.length() <= MAX_TEXT ? value : value.substring(0, MAX_TEXT);
    }

    private static <T> void writeList(RegistryFriendlyByteBuf buf, List<T> values, int max,
                                      StreamCodec<RegistryFriendlyByteBuf, T> codec) {
        int count = Math.min(values.size(), max);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) codec.encode(buf, values.get(i));
    }

    private static <T> List<T> readList(RegistryFriendlyByteBuf buf, int max,
                                       StreamCodec<RegistryFriendlyByteBuf, T> codec) {
        int count = buf.readVarInt();
        if (count < 0 || count > max) throw new IllegalArgumentException("Invalid dashboard list size: " + count);
        List<T> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) values.add(codec.decode(buf));
        return List.copyOf(values);
    }
}