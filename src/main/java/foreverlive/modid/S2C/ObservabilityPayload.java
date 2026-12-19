package foreverlive.modid.S2C;

import foreverlive.modid.domain.observability.*;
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
    private static final int MAX_AGENTS = 256;
    private static final int MAX_EVENTS = 128;
    private static final int MAX_NEEDS = 32;
    private static final int MAX_CANDIDATES = 32;
    private static final int MAX_RESOURCES = 64;
    private static final int MAX_TEXT = 256;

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

    public record AgentData(String actorId, String name, String activeGoal, long observedAt,
                            List<NeedData> needs, DecisionData decision, long resourceRevision,
                            List<ResourceData> resources) {
        static final StreamCodec<RegistryFriendlyByteBuf, AgentData> CODEC = StreamCodec.of(
                (b, v) -> {
                    b.writeUtf(shortText(v.actorId()), MAX_TEXT); b.writeUtf(shortText(v.name()), MAX_TEXT);
                    b.writeUtf(shortText(v.activeGoal()), MAX_TEXT); b.writeLong(v.observedAt());
                    writeList(b, v.needs(), MAX_NEEDS, NeedData.CODEC);
                    b.writeBoolean(v.decision() != null);
                    if (v.decision() != null) DecisionData.CODEC.encode(b, v.decision());
                    b.writeLong(v.resourceRevision());
                    writeList(b, v.resources(), MAX_RESOURCES, ResourceData.CODEC);
                },
                b -> {
                    String actorId = b.readUtf(MAX_TEXT), name = b.readUtf(MAX_TEXT);
                    String goal = b.readUtf(MAX_TEXT); long observed = b.readLong();
                    List<NeedData> needs = readList(b, MAX_NEEDS, NeedData.CODEC);
                    DecisionData decision = b.readBoolean() ? DecisionData.CODEC.decode(b) : null;
                    long revision = b.readLong();
                    return new AgentData(actorId, name, goal, observed, needs, decision, revision,
                            readList(b, MAX_RESOURCES, ResourceData.CODEC));
                });
        public AgentData { needs = List.copyOf(needs); resources = List.copyOf(resources); }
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