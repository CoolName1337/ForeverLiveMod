package foreverlive.modid.npc.components.memory;

import foreverlive.modid.domain.social.SocialEntry;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.npc.social.RelationshipGraphSavedData;
import foreverlive.modid.domain.memory.MemoryFact;
import foreverlive.modid.domain.perception.WorldPosition;

import foreverlive.modid.Foreverlive;
import foreverlive.modid.entities.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class NpcMemory {
    private static final int MAX_ENTRIES_PER_CAT = 50;
    private static final long ENTITY_OBSERVATION_TTL_TICKS = 600L;
    private final NpcEntity npc;
    private long lastScanTick = -1;

    // L0: Instant data
    public final List<Entity> nearestEntities = new ArrayList<>();
    public LivingEntity target;

    // L1: Transient data
    private final Map<MemoryCategory, List<MemoryEntry>> storage = new EnumMap<>(MemoryCategory.class);
    private final Map<MemoryCategory, List<MemoryEntry>> readOnlyStorage = new EnumMap<>(MemoryCategory.class);

    // L2: Persistent data
    private final Map<String, MemoryEntry> persistentFacts = new HashMap<>();

    public NpcMemory(NpcEntity npc) {
        for (MemoryCategory cat : MemoryCategory.values()) {
            List<MemoryEntry> entries = new ArrayList<>(MAX_ENTRIES_PER_CAT);
            storage.put(cat, entries);
            readOnlyStorage.put(cat, Collections.unmodifiableList(entries));
        }
        this.npc = npc;
    }
    private boolean isNewScanTick() {
        long now = npc.level().getGameTime();
        if (now > lastScanTick) {
            lastScanTick = now;
            return true;
        }
        return false;
    }

    public void updateL0(List<Entity> visibleNow) {
        if (isNewScanTick()) {
            this.nearestEntities.clear();
            this.nearestEntities.addAll(visibleNow);
        }
    }

    public void rememberEntity(MemoryCategory cat, BlockPos pos, UUID uuid, MemoryTag... tags) {
        // 1. Ищем, а не помним ли мы уже этого бедолагу?
        MemoryEntry existing = findEntry(cat, uuid, null);

        if (existing != null) {
            // Refresh known facts without downgrading persistent memories.
            long now = npc.level().getGameTime();
            existing.setPosition(pos.immutable());
            existing.setWhen(now);
            existing.addTags(tags);
            existing.setImportance(Math.max(existing.getImportance(), 70));
            // Entity observations are time-bound evidence, never permanent world facts.
            existing.setExpires(now + ENTITY_OBSERVATION_TTL_TICKS);
            promoteEntityObservationToTransient(existing);
            mirrorDomainFact(existing);
        } else {
            // Создаем новую запись, если раньше не видели
            long now = npc.level().getGameTime();
            MemoryEntry newEntry = new MemoryEntry(cat, EnumSet.of(MemoryTag.ENTITY, tags), 70,
                    now, now + ENTITY_OBSERVATION_TTL_TICKS, pos, uuid);
            remember(newEntry);
        }
    }
    public void rememberBlock(MemoryCategory category, BlockPos pos, MemoryTag... tags) {
        MemoryEntry existing = findEntry(category, null, pos);
        long now = npc.level().getGameTime();

        if (existing == null) {
            EnumSet<MemoryTag> tagSet = EnumSet.noneOf(MemoryTag.class);
            for (MemoryTag t : tags) tagSet.add(t);

            // Важно: если сундук пустой, ставим низкую важность, чтобы он быстрее вылетел из памяти
            int importance = tagSet.contains(MemoryTag.EMPTY) ? 10 : 50;

            this.remember(new MemoryEntry(category, tagSet, importance, now, -1, pos.immutable(), null));
        } else {
            existing.setWhen(now);
            for (MemoryTag t : tags) {
                // Если нашли еду, убираем тег "пусто"
                if (t == MemoryTag.FOOD) {
                    existing.removeTag(MemoryTag.EMPTY);
                    existing.removeTag(MemoryTag.EMPTY_FOOD);
                }
                if (t == MemoryTag.EMPTY_FOOD) existing.removeTag(MemoryTag.FOOD);
                if (t == MemoryTag.WATER) existing.removeTag(MemoryTag.EMPTY_WATER);
                if (t == MemoryTag.EMPTY_WATER) existing.removeTag(MemoryTag.WATER);
                existing.addTags(t);
            }
            mirrorDomainFact(existing);
        }
    }
    /** Records a temporary observation about a known block (for example, current container stock). */
    public void rememberBlockObservation(MemoryCategory category, BlockPos pos, long ttl, MemoryTag... tags) {
        MemoryEntry existing = findEntry(category, null, pos);
        long now = npc.level().getGameTime();
        if (existing == null) {
            EnumSet<MemoryTag> tagSet = EnumSet.noneOf(MemoryTag.class);
            Collections.addAll(tagSet, tags);
            existing = new MemoryEntry(category, tagSet, 60, now, now + Math.max(1L, ttl), pos.immutable(), null);
            storage.get(category).add(existing);
        } else {
            existing.setWhen(now);
            existing.setExpires(now + Math.max(1L, ttl));
            for (MemoryTag tag : tags) {
                if (tag == MemoryTag.FOOD) existing.removeTag(MemoryTag.EMPTY_FOOD);
                if (tag == MemoryTag.EMPTY_FOOD) existing.removeTag(MemoryTag.FOOD);
                existing.addTags(tag);
            }
            promoteEntityObservationToTransient(existing);
        }
        mirrorDomainFact(existing);
    }

    private void promoteEntityObservationToTransient(MemoryEntry entry) {
        persistentFacts.entrySet().removeIf(existing -> existing.getValue() == entry);
        List<MemoryEntry> entries = storage.get(entry.getCategory());
        if (!entries.contains(entry)) {
            entries.removeIf(existing -> isSameTarget(existing, entry));
            entries.add(entry);
        }
    }

    private @Nullable MemoryEntry findEntry(MemoryCategory category, @Nullable UUID uuid, @Nullable BlockPos pos) {
        List<MemoryEntry> entries = storage.get(category);
        for (MemoryEntry e : entries) {
            if (uuid != null && uuid.equals(e.getEntityId())) return e;
            if (pos != null && pos.equals(e.getPosition())) return e;
        }
        // Не забываем проверить L2 (Persistent)
        for (MemoryEntry e : persistentFacts.values()) {
            if (e.getCategory() == category) {
                if (uuid != null && uuid.equals(e.getEntityId())) return e;
                if (pos != null && pos.equals(e.getPosition())) return e;
            }
        }
        return null;
    }

    public void remember(MemoryEntry entry) {
        mirrorDomainFact(entry);
        if (entry.isPersistent() || entry.getImportance() >= 90) {
            String key = entry.getCategory().name() + "_" + (entry.getEntityId() != null ? entry.getEntityId() : entry.getPosition());
            persistentFacts.put(key, entry);
            return;
        }

        List<MemoryEntry> entries = storage.get(entry.getCategory());
        entries.removeIf(e -> isSameTarget(e, entry));
        entries.add(entry);

        if (entries.size() > MAX_ENTRIES_PER_CAT) {
            int leastImportantIndex = 0;
            int leastImportance = Integer.MAX_VALUE;
            for (int i = 0; i < entries.size(); i++) {
                int importance = entries.get(i).getImportance();
                if (importance < leastImportance) {
                    leastImportance = importance;
                    leastImportantIndex = i;
                }
            }
            entries.remove(leastImportantIndex);
        }
    }
    private boolean isSameTarget(MemoryEntry a, MemoryEntry b) {
        if (a.getEntityId() != null && b.getEntityId() != null)
            return a.getEntityId().equals(b.getEntityId());

        if (a.getPosition() != null && b.getPosition() != null) {
            return a.getPosition().equals(b.getPosition());
        }
        return false;
    }

    /** Returns whether a hostile is currently present in the perception buffer. */
    public boolean hasThreats() {
        for (Entity entity : nearestEntities) {
            if (entity instanceof net.minecraft.world.entity.monster.Monster && entity.isAlive()) return true;
        }
        return false;
    }

    public Optional<MemoryEntry> getBest(MemoryCategory category) {
        return getBest(category, null, null);
    }

    public Optional<MemoryEntry> getBest(MemoryCategory category, MemoryTag... tags) {
        return getBest(category, null, tags);
    }

    public Optional<MemoryEntry> getBest(MemoryCategory category, BlockPos pos) {
        return getBest(category, pos, null);
    }

    public Optional<MemoryEntry> getBest(MemoryCategory category, @Nullable BlockPos currentPos, MemoryTag... requiredTags) {
        // Scan both tiers in place; avoid allocating and copying a combined candidate list.
        MemoryEntry best = null;
        double minWeight = Double.MAX_VALUE;
        long timeNow = npc.level().getGameTime();
        List<MemoryEntry> transientEntries = storage.get(category);

        for (int i = 0, size = transientEntries.size(); i < size; i++) {
            MemoryEntry entry = transientEntries.get(i);
            if (entry.isExpired(timeNow)) continue;
            if (requiredTags != null && requiredTags.length > 0 && !entry.hasAllTags(requiredTags)) continue;
            double weight = memoryWeight(entry, currentPos, timeNow);
            if (weight < minWeight) {
                minWeight = weight;
                best = entry;
            }
        }
        for (MemoryEntry entry : persistentFacts.values()) {
            if (entry.getCategory() != category || entry.isExpired(timeNow)) continue;
            if (requiredTags != null && requiredTags.length > 0 && !entry.hasAllTags(requiredTags)) continue;
            double weight = memoryWeight(entry, currentPos, timeNow);
            if (weight < minWeight) {
                minWeight = weight;
                best = entry;
            }
        }
        return Optional.ofNullable(best);
    }

    private double memoryWeight(MemoryEntry entry, @Nullable BlockPos currentPos, long timeNow) {
        BlockPos position = entry.getPosition();
        double distanceSquared = currentPos != null && position != null ? position.distSqr(currentPos) : 0;
        long age = Math.max(0L, timeNow - entry.getWhen());
        return distanceSquared / (entry.getImportance() + 1.0) + age / 100.0;
    }
    public void forgetAt(MemoryCategory category, BlockPos pos) {
        if (pos == null) return;
        npc.agentState().memory().forget(category.name(), toWorldPosition(pos));
        storage.get(category).removeIf(e -> pos.equals(e.getPosition()));
        persistentFacts.entrySet().removeIf(entry ->
                entry.getValue().getCategory() == category && pos.equals(entry.getValue().getPosition()));
    }

    public List<MemoryEntry> getAllByCategory(MemoryCategory category){
        long now = npc.level().getGameTime();
        List<MemoryEntry> entries = storage.get(category);
        entries.removeIf(entry -> entry.isExpired(now));
        List<MemoryEntry> result = new ArrayList<>(entries);
        persistentFacts.values().stream()
                .filter(entry -> entry.getCategory() == category && !entry.isExpired(now))
                .forEach(result::add);
        return List.copyOf(result);
    }
    public void tick(long currentTick) {
        npc.agentState().memory().expire(currentTick);
        for (List<MemoryEntry> list : storage.values()) {
            list.removeIf(e -> e.isExpired(currentTick));
        }
        persistentFacts.entrySet().removeIf(entry -> entry.getValue().isExpired(currentTick));
        persistentFacts.entrySet().removeIf(entry -> entry.getValue().isExpired(currentTick));
        // L0 выметаем только если сенсоры долго не работали (страховка)
        if ((currentTick - lastScanTick) > 100) {
            nearestEntities.clear();
        }
    }
    public void invalidate(MemoryCategory category, BlockPos pos) {
        if (pos == null) return;
        npc.agentState().memory().forget(category.name(), toWorldPosition(pos));
        // Удаляем из рабочей памяти
        storage.get(category).removeIf(e -> pos.equals(e.getPosition()));
        // Удаляем из постоянной
        persistentFacts.entrySet().removeIf(entry -> pos.equals(entry.getValue().getPosition()));
    }
    public void save(ValueOutput out) {
        // 1. Сохраняем L1 (Transient)
        for (MemoryCategory cat : MemoryCategory.values()) {
            List<MemoryEntry> entries = storage.get(cat);
            if (entries.isEmpty()) continue; // Пропускаем пустые категории

            out.putInt(cat.getKey() + "_size", entries.size());
            for (int i = 0; i < entries.size(); i++) {
                saveEntry(out, entries.get(i), cat.getKey() + "_" + i + "_");
            }
        }

        // 2. Сохраняем L2 (Persistent) — КРИТИЧНО!
        out.putInt("persistent_size", persistentFacts.size());
        int idx = 0;
        for (MemoryEntry e : persistentFacts.values()) {
            saveEntry(out, e, "pers_" + idx++ + "_");
        }


    }

    private void saveEntry(ValueOutput out, MemoryEntry e, String prefix) {
        out.putString(prefix + "cat", e.getCategory().name());
        // Теги через битовую масочку — экономим место
        long maskLow = 0;
        long maskHigh = 0;

        for (MemoryTag t : e.getTags()) {
            int ordinal = t.ordinal();
            if (ordinal < 64) {
                maskLow |= (1L << ordinal);
            } else {
                maskHigh |= (1L << (ordinal - 64));
            }
        }
        out.putLong(prefix + "ml", maskLow);
        out.putLong(prefix + "mh", maskHigh);

        out.putLong(prefix + "w", e.getWhen());
        out.putLong(prefix + "p", e.getPosition() == null ? -1L : e.getPosition().asLong());
        out.putInt(prefix + "i", e.getImportance());
        out.putLong(prefix + "x", e.getExpires());

        if (e.getEntityId() != null) {
            out.putLong(prefix + "e_id_m", e.getEntityId().getMostSignificantBits());
            out.putLong(prefix + "e_id_l", e.getEntityId().getLeastSignificantBits());
        } else {
            out.putLong(prefix + "e_id_m", -1L);
        }
    }
    public void read(ValueInput in) {
        // 1. Чистим текущее состояние
        for (List<MemoryEntry> entries : storage.values()) entries.clear();
        persistentFacts.clear();

        // 2. Читаем L1 (Transient)
        for (MemoryCategory cat : MemoryCategory.values()) {
            int size = Math.min(MAX_ENTRIES_PER_CAT, Math.max(0, in.getIntOr(cat.getKey() + "_size", 0)));
            for (int i = 0; i < size; i++) {
                MemoryEntry entry = readEntry(in, cat.getKey() + "_" + i + "_", cat);
                if (entry != null) storage.get(cat).add(entry);
            }
        }

        // 3. Читаем L2 (Persistent)
        int pSize = Math.min(4096, Math.max(0, in.getIntOr("persistent_size", 0)));
        for (int i = 0; i < pSize; i++) {
            String catName = in.getStringOr("pers_" + i + "_cat", "WORLD");
            MemoryCategory cat;
            try {
                cat = MemoryCategory.valueOf(catName);
            } catch (IllegalArgumentException ignored) {
                Foreverlive.LOGGER.warn("Skipping memory fact with unknown category: {}", catName);
                continue;
            }

            MemoryEntry entry = readEntry(in, "pers_" + i + "_", cat);
            if (entry != null) {
                // Older saves incorrectly kept observed entities forever. Migrate them to
                // transient observations and bound their lifetime after the next load.
                if (entry.getEntityId() != null) {
                    if (entry.isPersistent()) {
                        entry.setExpires(npc.level().getGameTime() + ENTITY_OBSERVATION_TTL_TICKS);
                    }
                    storage.get(cat).add(entry);
                } else {
                    String key = cat.name() + "_" + entry.getPosition();
                    persistentFacts.put(key, entry);
                }
            }
        }

        // 4. Restore social relationships. Older saves have no social_schema and remain valid.
        int socialSchema = in.getIntOr("social_schema", 0);
        List<SocialEntry> restoredRelations = new ArrayList<>();
        if (socialSchema == 1) {
            int socialSize = Math.min(20, Math.max(0, in.getIntOr("social_size", 0)));
            for (int i = 0; i < socialSize; i++) {
                String prefix = "social_" + i + "_";
                String savedId = in.getStringOr(prefix + "uuid", "");
                ActorId targetId;
                try {
                    targetId = ActorId.parse(savedId);
                } catch (IllegalArgumentException exception) {
                    Foreverlive.LOGGER.warn("Skipping social memory entry with invalid actor UUID: {}", savedId);
                    continue;
                }

                restoredRelations.add(new SocialEntry(
                        targetId,
                        in.getFloatOr(prefix + "opinion", 0.0f),
                        in.getFloatOr(prefix + "trust", 50.0f),
                        in.getFloatOr(prefix + "fear", 0.0f),
                        in.getFloatOr(prefix + "respect", 50.0f),
                        in.getLongOr(prefix + "last_tick", 0L)
                ));
            }
        } else if (socialSchema != 0) {
            Foreverlive.LOGGER.warn("Unsupported social memory schema {}; skipping relationship data", socialSchema);
        }
        rebuildDomainMemory();
        // Older entity saves stored social relations per NPC. Migrate them into the
        // world-level graph; subsequent saves no longer duplicate this data per entity.
        if (socialSchema == 1 && npc.level() instanceof ServerLevel serverLevel) {
            RelationshipGraphSavedData.get(serverLevel.getServer())
                    .importLegacy(npc.actorId(), restoredRelations, serverLevel.getGameTime());
        }
    }

    private WorldPosition toWorldPosition(BlockPos pos) {
        return new WorldPosition(npc.level().dimension().toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    /** Projects Minecraft-backed memory entries into the pure domain memory model. */
    private void mirrorDomainFact(MemoryEntry entry) {
        BlockPos pos = entry.getPosition();
        UUID entityId = entry.getEntityId();
        if (pos == null && entityId == null) return;
        Set<String> tags = new HashSet<>();
        for (MemoryTag tag : entry.getTags()) tags.add(tag.name());
        npc.agentState().memory().remember(new MemoryFact(
                entry.getCategory().name(),
                tags,
                entry.getImportance(),
                entry.getWhen(),
                entry.getExpires(),
                entityId == null ? null : ActorId.fromUuid(entityId),
                pos == null ? null : toWorldPosition(pos)
        ));
    }

    private void rebuildDomainMemory() {
        var domainMemory = npc.agentState().memory();
        domainMemory.clear();
        for (List<MemoryEntry> entries : storage.values()) {
            for (MemoryEntry entry : entries) mirrorDomainFact(entry);
        }
        for (MemoryEntry entry : persistentFacts.values()) mirrorDomainFact(entry);
    }

    private @Nullable MemoryEntry readEntry(ValueInput in, String prefix, MemoryCategory cat) {
        // Читаем маски тегов
        long ml = in.getLongOr(prefix + "ml", 0L);
        long mh = in.getLongOr(prefix + "mh", 0L);

        EnumSet<MemoryTag> tags = EnumSet.noneOf(MemoryTag.class);
        for (MemoryTag t : MemoryTag.values()) {
            int ord = t.ordinal();
            if (ord < 64) {
                if ((ml & (1L << ord)) != 0) tags.add(t);
            } else {
                if ((mh & (1L << (ord - 64))) != 0) tags.add(t);
            }
        }

        // Позиция
        long posLong = in.getLongOr(prefix + "p", -1L);
        BlockPos pos = posLong != -1L ? BlockPos.of(posLong) : null;

        // Данные
        long time = in.getLongOr(prefix + "w", 0L);
        int imp = in.getIntOr(prefix + "i", 0);
        long exp = in.getLongOr(prefix + "x", -1L);

        // UUID
        long mBits = in.getLongOr(prefix + "e_id_m", -1L);
        UUID e_id = null;
        if (mBits != -1L) {
            long lBits = in.getLongOr(prefix + "e_id_l", 0L);
            e_id = new UUID(mBits, lBits);
        }

        return new MemoryEntry(cat, tags, imp, time, exp, pos, e_id);
    }
    private @Nullable MemoryCategory safeGetCategory(ValueInput in, String key) {
        String name = in.getStringOr(key, "ENTITIES");
        try {
            return MemoryCategory.valueOf(name);
        } catch (IllegalArgumentException e) {
            Foreverlive.LOGGER.warn("Memory category not found. Key: {}", key);
            return null;
        }
    }
}