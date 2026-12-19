package foreverlive.modid.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.settlement.Settlement;
import foreverlive.modid.domain.settlement.SettlementId;
import foreverlive.modid.domain.settlement.SettlementRepository;
import foreverlive.modid.domain.shared.ActorId;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Overworld-scoped persistence adapter; settlement data is not tied to loaded chunks. */
public final class SettlementSavedData extends SavedData implements SettlementRepository {
    private record Entry(String id, String name, String dimension, int x, int y, int z,
                         int radius, List<String> residents) {
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(Entry::id),
                Codec.STRING.fieldOf("name").forGetter(Entry::name),
                Codec.STRING.fieldOf("dimension").forGetter(Entry::dimension),
                Codec.INT.fieldOf("x").forGetter(Entry::x),
                Codec.INT.fieldOf("y").forGetter(Entry::y),
                Codec.INT.fieldOf("z").forGetter(Entry::z),
                Codec.INT.fieldOf("radius").forGetter(Entry::radius),
                Codec.STRING.listOf().optionalFieldOf("residents", List.of()).forGetter(Entry::residents)
        ).apply(instance, Entry::new));

        static Entry from(Settlement settlement) {
            return new Entry(settlement.id().toString(), settlement.name(), settlement.center().dimension(),
                    settlement.center().x(), settlement.center().y(), settlement.center().z(),
                    settlement.radiusBlocks(),
                    settlement.residents().stream().map(ActorId::toString).toList());
        }

        Settlement toDomain() {
            return new Settlement(SettlementId.parse(id), name,
                    new WorldPosition(dimension, x, y, z), radius,
                    residents.stream().map(ActorId::parse)
                            .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new)));
        }
    }

    private static final Codec<SettlementSavedData> CODEC = Entry.CODEC.listOf()
            .xmap(SettlementSavedData::new,
                    data -> data.entries.values().stream().map(Entry::from).toList());

    private static final SavedDataType<SettlementSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("forever_live", "settlements"),
            SettlementSavedData::new,
            CODEC,
            null
    );

    private final Map<SettlementId, Settlement> entries = new LinkedHashMap<>();

    public SettlementSavedData() {
    }

    private SettlementSavedData(List<Entry> stored) {
        for (Entry entry : stored) {
            Settlement settlement = entry.toDomain();
            entries.put(settlement.id(), settlement);
        }
    }

    public static SettlementSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    @Override
    public boolean add(Settlement settlement) {
        if (entries.containsKey(settlement.id()) || findByName(settlement.name()).isPresent()) return false;
        entries.put(settlement.id(), settlement);
        setDirty();
        return true;
    }

    @Override
    public boolean update(Settlement settlement) {
        if (!entries.containsKey(settlement.id())) return false;
        Optional<Settlement> duplicateName = findByName(settlement.name());
        if (duplicateName.isPresent() && !duplicateName.get().id().equals(settlement.id())) return false;
        entries.put(settlement.id(), settlement);
        setDirty();
        return true;
    }

    @Override
    public Optional<Settlement> findById(SettlementId id) {
        return Optional.ofNullable(entries.get(id));
    }

    @Override
    public Optional<Settlement> findByName(String name) {
        if (name == null) return Optional.empty();
        return entries.values().stream()
                .filter(value -> value.name().equalsIgnoreCase(name.trim()))
                .findFirst();
    }

    @Override
    public Optional<Settlement> findByResident(ActorId resident) {
        if (resident == null) return Optional.empty();
        return entries.values().stream()
                .filter(value -> value.residents().contains(resident))
                .findFirst();
    }

    @Override
    public List<Settlement> findAll() {
        return List.copyOf(entries.values());
    }
}
