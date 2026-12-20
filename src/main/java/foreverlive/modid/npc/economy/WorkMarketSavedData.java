package foreverlive.modid.npc.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.domain.economy.work.WorkContractId;
import foreverlive.modid.domain.economy.work.WorkOffer;
import foreverlive.modid.domain.economy.work.WorkOfferBoard;
import foreverlive.modid.domain.economy.work.WorkOfferId;
import foreverlive.modid.domain.economy.work.WorkProjectId;
import foreverlive.modid.domain.shared.ActorId;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Versioned world-level persistence for the voluntary labour market.
 *
 * <p>Physical goods remain in actor inventories. This data stores only offers,
 * contract state and market visibility; it never duplicates ownership balances.</p>
 */
public final class WorkMarketSavedData extends SavedData {
    private static final int SCHEMA_VERSION = 1;

    private record ResourceEntry(String id, long amount) {
        private static final Codec<ResourceEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(ResourceEntry::id),
                Codec.LONG.fieldOf("amount").forGetter(ResourceEntry::amount)
        ).apply(instance, ResourceEntry::new));
    }

    private static final Codec<ResourceBundle> RESOURCE_BUNDLE_CODEC = ResourceEntry.CODEC.listOf().xmap(
            entries -> {
                Map<ResourceId, Long> amounts = new LinkedHashMap<>();
                for (ResourceEntry entry : entries) {
                    amounts.merge(new ResourceId(entry.id()), entry.amount(), Math::addExact);
                }
                return amounts.isEmpty() ? ResourceBundle.empty() : ResourceBundle.of(amounts);
            },
            bundle -> bundle.amounts().entrySet().stream()
                    .map(entry -> new ResourceEntry(entry.getKey().value(), entry.getValue())).toList()
    );

    private record OfferEntry(
            String id, String issuer, String taskType, String title, String description,
            ResourceBundle materials, ResourceBundle output, ResourceBundle reward,
            long createdAt, long expiresAt, String projectId, int workerSlots
    ) {
        private static final Codec<OfferEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(OfferEntry::id),
                Codec.STRING.fieldOf("issuer").forGetter(OfferEntry::issuer),
                Codec.STRING.fieldOf("task_type").forGetter(OfferEntry::taskType),
                Codec.STRING.fieldOf("title").forGetter(OfferEntry::title),
                Codec.STRING.fieldOf("description").forGetter(OfferEntry::description),
                RESOURCE_BUNDLE_CODEC.fieldOf("materials").forGetter(OfferEntry::materials),
                RESOURCE_BUNDLE_CODEC.fieldOf("output").forGetter(OfferEntry::output),
                RESOURCE_BUNDLE_CODEC.fieldOf("reward").forGetter(OfferEntry::reward),
                Codec.LONG.fieldOf("created_at").forGetter(OfferEntry::createdAt),
                Codec.LONG.fieldOf("expires_at").forGetter(OfferEntry::expiresAt),
                Codec.STRING.optionalFieldOf("project_id", "").forGetter(OfferEntry::projectId),
                Codec.INT.fieldOf("worker_slots").forGetter(OfferEntry::workerSlots)
        ).apply(instance, OfferEntry::new));

        static OfferEntry from(WorkOffer offer) {
            return new OfferEntry(offer.id().value().toString(), offer.issuerId().toString(),
                    offer.taskType(), offer.title(), offer.description(), offer.requiredMaterials(),
                    offer.expectedOutput(), offer.reward(), offer.createdAt(), offer.expiresAt(),
                    offer.projectId() == null ? "" : offer.projectId().value().toString(), offer.workerSlots());
        }

        WorkOffer toDomain() {
            WorkProjectId project = projectId.isBlank() ? null
                    : new WorkProjectId(UUID.fromString(projectId));
            return new WorkOffer(new WorkOfferId(UUID.fromString(id)), ActorId.parse(issuer), taskType,
                    title, description, materials, output, reward, createdAt, expiresAt, project, workerSlots);
        }
    }

    private record ContractEntry(
            String id, String offerId, String worker, long acceptedAt,
            String status, long finishedAt, String outcome, boolean materialsReleased
    ) {
        private static final Codec<ContractEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(ContractEntry::id),
                Codec.STRING.fieldOf("offer_id").forGetter(ContractEntry::offerId),
                Codec.STRING.fieldOf("worker").forGetter(ContractEntry::worker),
                Codec.LONG.fieldOf("accepted_at").forGetter(ContractEntry::acceptedAt),
                Codec.STRING.fieldOf("status").forGetter(ContractEntry::status),
                Codec.LONG.fieldOf("finished_at").forGetter(ContractEntry::finishedAt),
                Codec.STRING.fieldOf("outcome").forGetter(ContractEntry::outcome),
                Codec.BOOL.optionalFieldOf("materials_released", false).forGetter(ContractEntry::materialsReleased)
        ).apply(instance, ContractEntry::new));

        static ContractEntry from(WorkContract contract) {
            return new ContractEntry(contract.id().value().toString(),
                    contract.offer().id().value().toString(), contract.workerId().toString(),
                    contract.acceptedAt(), contract.status().name(), contract.finishedAt(), contract.outcome(),
                    contract.materialsReleased());
        }

        WorkContract toDomain(WorkOffer offer) {
            return WorkContract.restore(new WorkContractId(UUID.fromString(id)), offer,
                    ActorId.parse(worker), acceptedAt, WorkContract.Status.valueOf(status), finishedAt, outcome,
                    materialsReleased);
        }
    }

    private record StoredMarket(
            int schemaVersion, List<OfferEntry> offers, List<String> openOfferIds, List<ContractEntry> contracts
    ) {
        private static final Codec<StoredMarket> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("schema_version").forGetter(StoredMarket::schemaVersion),
                OfferEntry.CODEC.listOf().fieldOf("offers").forGetter(StoredMarket::offers),
                Codec.STRING.listOf().fieldOf("open_offer_ids").forGetter(StoredMarket::openOfferIds),
                ContractEntry.CODEC.listOf().fieldOf("contracts").forGetter(StoredMarket::contracts)
        ).apply(instance, StoredMarket::new));
    }

    private static final Codec<WorkMarketSavedData> CODEC = StoredMarket.CODEC.xmap(
            WorkMarketSavedData::new,
            data -> new StoredMarket(SCHEMA_VERSION,
                    data.board.allOffers().stream().map(OfferEntry::from).toList(),
                    data.board.openOfferIds().stream().map(id -> id.value().toString()).toList(),
                    data.board.contracts().stream().map(ContractEntry::from).toList())
    );

    private static final SavedDataType<WorkMarketSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("forever_live", "work_market"),
            WorkMarketSavedData::new,
            CODEC,
            null
    );

    private final WorkOfferBoard board = new WorkOfferBoard();

    public WorkMarketSavedData() { }

    private WorkMarketSavedData(StoredMarket stored) {
        if (stored.schemaVersion() != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported work market schema: " + stored.schemaVersion());
        }
        Map<WorkOfferId, WorkOffer> offers = new LinkedHashMap<>();
        for (OfferEntry entry : stored.offers()) {
            WorkOffer offer = entry.toDomain();
            if (offers.putIfAbsent(offer.id(), offer) != null) {
                throw new IllegalArgumentException("Duplicate persisted work offer");
            }
        }
        List<WorkContract> contracts = stored.contracts().stream().map(entry -> {
            WorkOffer offer = offers.get(new WorkOfferId(UUID.fromString(entry.offerId())));
            if (offer == null) throw new IllegalArgumentException("Contract references a missing offer");
            return entry.toDomain(offer);
        }).toList();
        Set<WorkOfferId> openIds = stored.openOfferIds().stream()
                .map(id -> new WorkOfferId(UUID.fromString(id))).collect(java.util.stream.Collectors.toSet());
        board.restoreSnapshot(offers.values(), contracts, openIds);
    }

    public static WorkMarketSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public WorkOfferBoard board() { return board; }

    /** Mark after any board mutation; the domain board itself stays Minecraft-free. */
    public void markChanged() { setDirty(); }
}
