package foreverlive.modid.S2C;

import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.domain.economy.work.WorkOffer;
import foreverlive.modid.domain.economy.work.WorkProject;
import foreverlive.modid.npc.economy.WorkMarketSavedData;
import foreverlive.modid.npc.economy.WorkProjectSavedData;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.stream.Collectors;

/** Bounded read model for Job Board developer inspection; contains no mutable domain objects. */
public record WorkMarketPayload(List<ProjectData> projects, List<OfferData> offers,
                                List<ContractData> contracts) implements CustomPacketPayload {
    private static final int MAX_ENTRIES = 64;
    private static final int MAX_TEXT = 256;

    public static final Type<WorkMarketPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("forever_live", "work_market"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WorkMarketPayload> CODEC =
            StreamCodec.of((buf, value) -> {
                writeList(buf, value.projects(), ProjectData.CODEC);
                writeList(buf, value.offers(), OfferData.CODEC);
                writeList(buf, value.contracts(), ContractData.CODEC);
            }, buf -> new WorkMarketPayload(readList(buf, ProjectData.CODEC),
                    readList(buf, OfferData.CODEC), readList(buf, ContractData.CODEC)));

    public WorkMarketPayload {
        projects = List.copyOf(projects);
        offers = List.copyOf(offers);
        contracts = List.copyOf(contracts);
        if (projects.size() > MAX_ENTRIES || offers.size() > MAX_ENTRIES || contracts.size() > MAX_ENTRIES)
            throw new IllegalArgumentException("Work market payload exceeds limits");
    }

    public static WorkMarketPayload empty() { return new WorkMarketPayload(List.of(), List.of(), List.of()); }

    public static WorkMarketPayload snapshot(ServerLevel level) {
        var market = WorkMarketSavedData.get(level).board();
        var projects = WorkProjectSavedData.get(level).board().allProjects().stream()
                .map(project -> new ProjectData(project.id().value().toString(), project.founderId().toString(),
                        project.title(), project.description(), project.status().name(),
                        bundle(project.target()), bundle(project.deliveredBundle()),
                        project.contributions().entrySet().stream()
                                .map(entry -> new ContributionData(entry.getKey().toString(), bundle(entry.getValue())))
                                .toList(),
                        project.createdAt(), project.finishedAt()))
                .limit(MAX_ENTRIES).toList();
        var offers = market.allOffers().stream()
                .map(offer -> new OfferData(offer.id().value().toString(), offer.issuerId().toString(),
                        offer.taskType(), offer.title(), offer.description(), bundle(offer.requiredMaterials()),
                        bundle(offer.expectedOutput()), bundle(offer.reward()), offer.expiresAt(),
                        offer.projectId() == null ? "" : offer.projectId().value().toString(),
                        market.remainingSlots(offer.id())))
                .limit(MAX_ENTRIES).toList();
        var contracts = market.contracts().stream()
                .map(contract -> new ContractData(contract.id().value().toString(),
                        contract.offer().id().value().toString(), contract.issuerId().toString(),
                        contract.workerId().toString(), contract.offer().title(), contract.status().name(),
                        contract.acceptedAt(), contract.finishedAt(), contract.outcome()))
                .limit(MAX_ENTRIES).toList();
        return new WorkMarketPayload(projects, offers, contracts);
    }

    private static String bundle(foreverlive.modid.domain.economy.resource.ResourceBundle bundle) {
        if (bundle.isEmpty()) return "—";
        return bundle.amounts().entrySet().stream()
                .map(entry -> entry.getKey().value() + " ×" + entry.getValue())
                .collect(Collectors.joining(", "));
    }

    public record ContributionData(String actorId, String goods) {
        static final StreamCodec<RegistryFriendlyByteBuf, ContributionData> CODEC = StreamCodec.of(
                (b, v) -> { write(b, v.actorId()); write(b, v.goods()); },
                b -> new ContributionData(read(b), read(b)));
    }

    public record ProjectData(String id, String founder, String title, String description, String status,
                              String target, String delivered, List<ContributionData> contributors,
                              long createdAt, long finishedAt) {
        static final StreamCodec<RegistryFriendlyByteBuf, ProjectData> CODEC = StreamCodec.of(
                (b, v) -> {
                    write(b, v.id()); write(b, v.founder()); write(b, v.title()); write(b, v.description());
                    write(b, v.status()); write(b, v.target()); write(b, v.delivered());
                    writeList(b, v.contributors(), ContributionData.CODEC);
                    b.writeLong(v.createdAt()); b.writeLong(v.finishedAt());
                },
                b -> new ProjectData(read(b), read(b), read(b), read(b), read(b), read(b), read(b),
                        readList(b, ContributionData.CODEC), b.readLong(), b.readLong()));
        public ProjectData { contributors = List.copyOf(contributors); }
    }

    public record OfferData(String id, String issuer, String task, String title, String description,
                            String materials, String output, String reward, long expiresAt,
                            String projectId, int remainingSlots) {
        static final StreamCodec<RegistryFriendlyByteBuf, OfferData> CODEC = StreamCodec.of(
                (b, v) -> {
                    write(b, v.id()); write(b, v.issuer()); write(b, v.task()); write(b, v.title());
                    write(b, v.description()); write(b, v.materials()); write(b, v.output()); write(b, v.reward());
                    b.writeLong(v.expiresAt()); write(b, v.projectId()); b.writeVarInt(v.remainingSlots());
                },
                b -> new OfferData(read(b), read(b), read(b), read(b), read(b), read(b), read(b), read(b),
                        b.readLong(), read(b), b.readVarInt()));
    }

    public record ContractData(String id, String offerId, String issuer, String worker, String title,
                               String status, long acceptedAt, long finishedAt, String outcome) {
        static final StreamCodec<RegistryFriendlyByteBuf, ContractData> CODEC = StreamCodec.of(
                (b, v) -> {
                    write(b, v.id()); write(b, v.offerId()); write(b, v.issuer()); write(b, v.worker());
                    write(b, v.title()); write(b, v.status()); b.writeLong(v.acceptedAt());
                    b.writeLong(v.finishedAt()); write(b, v.outcome());
                },
                b -> new ContractData(read(b), read(b), read(b), read(b), read(b), read(b),
                        b.readLong(), b.readLong(), read(b)));
    }

    private static void write(RegistryFriendlyByteBuf buf, String value) {
        String safe = value == null ? "" : value;
        buf.writeUtf(safe.length() <= MAX_TEXT ? safe : safe.substring(0, MAX_TEXT), MAX_TEXT);
    }
    private static String read(RegistryFriendlyByteBuf buf) { return buf.readUtf(MAX_TEXT); }

    private static <T> void writeList(RegistryFriendlyByteBuf buf, List<T> values,
                                      StreamCodec<RegistryFriendlyByteBuf, T> codec) {
        if (values.size() > MAX_ENTRIES) throw new IllegalArgumentException("Too many market entries");
        buf.writeVarInt(values.size());
        values.forEach(value -> codec.encode(buf, value));
    }
    private static <T> List<T> readList(RegistryFriendlyByteBuf buf,
                                        StreamCodec<RegistryFriendlyByteBuf, T> codec) {
        int size = buf.readVarInt();
        if (size < 0 || size > MAX_ENTRIES) throw new IllegalArgumentException("Invalid market entry count");
        java.util.ArrayList<T> values = new java.util.ArrayList<>(size);
        for (int i = 0; i < size; i++) values.add(codec.decode(buf));
        return List.copyOf(values);
    }
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
