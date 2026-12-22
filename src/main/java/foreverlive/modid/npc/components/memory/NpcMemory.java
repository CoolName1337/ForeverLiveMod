package foreverlive.modid.npc.components.memory;

import foreverlive.modid.Foreverlive;
import foreverlive.modid.domain.memory.MemoryFact;
import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.SocialEntry;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.social.RelationshipGraphSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.*;

/**
 * Minecraft boundary adapter for the agent's domain memory.
 * AgentMemory is the only owner of semantic facts; this class handles live
 * perception, Minecraft value conversion, and entity NBT persistence.
 */
public final class NpcMemory {
    private static final long ENTITY_OBSERVATION_TTL_TICKS = 600L;
    private final NpcEntity npc;
    private long lastScanTick = -1L;
    public final List<Entity> nearestEntities = new ArrayList<>();
    public LivingEntity target;

    public NpcMemory(NpcEntity npc) {
        this.npc = Objects.requireNonNull(npc, "npc");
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
        if (!isNewScanTick()) return;
        nearestEntities.clear();
        nearestEntities.addAll(visibleNow);
    }

    public void rememberEntity(MemoryCategory category, BlockPos pos, UUID uuid, MemoryTag... tags) {
        long now = npc.level().getGameTime();
        MemoryFact existing = findFact(category, uuid, null);
        EnumSet<MemoryTag> merged = existing == null
                ? EnumSet.noneOf(MemoryTag.class) : decodeTags(existing.tags());
        merged.add(MemoryTag.ENTITY);
        Collections.addAll(merged, tags);
        npc.agentState().memory().remember(new MemoryFact(
                category.name(), encodeTags(merged), Math.max(70, existing == null ? 0 : existing.importance()),
                now, now + ENTITY_OBSERVATION_TTL_TICKS, ActorId.fromUuid(uuid), toWorldPosition(pos)));
    }

    public void rememberBlock(MemoryCategory category, BlockPos pos, MemoryTag... tags) {
        MemoryFact existing = findFact(category, null, pos);
        EnumSet<MemoryTag> merged = existing == null
                ? EnumSet.noneOf(MemoryTag.class) : decodeTags(existing.tags());
        applyTags(merged, tags);
        long now = npc.level().getGameTime();
        int importance = merged.contains(MemoryTag.EMPTY) ? 10
                : existing == null ? 50 : existing.importance();
        long expires = existing == null ? -1L : existing.expiresAtTick();
        npc.agentState().memory().remember(new MemoryFact(
                category.name(), encodeTags(merged), importance, now, expires,
                existing == null ? null : existing.subjectId(), toWorldPosition(pos)));
    }

    public void rememberBlockObservation(MemoryCategory category, BlockPos pos, long ttl, MemoryTag... tags) {
        MemoryFact existing = findFact(category, null, pos);
        EnumSet<MemoryTag> merged = existing == null
                ? EnumSet.noneOf(MemoryTag.class) : decodeTags(existing.tags());
        applyTags(merged, tags);
        long now = npc.level().getGameTime();
        npc.agentState().memory().remember(new MemoryFact(
                category.name(), encodeTags(merged), existing == null ? 60 : existing.importance(),
                now, now + Math.max(1L, ttl), existing == null ? null : existing.subjectId(),
                toWorldPosition(pos)));
    }

    public void remember(MemoryEntry entry) {
        Objects.requireNonNull(entry, "entry");
        BlockPos pos = entry.getPosition();
        UUID entityId = entry.getEntityId();
        if (pos == null && entityId == null) return;
        npc.agentState().memory().remember(new MemoryFact(
                entry.getCategory().name(), encodeTags(entry.getTags()), entry.getImportance(),
                entry.getWhen(), entry.getExpires(),
                entityId == null ? null : ActorId.fromUuid(entityId),
                pos == null ? null : toWorldPosition(pos)));
    }

    private static void applyTags(EnumSet<MemoryTag> current, MemoryTag... updates) {
        for (MemoryTag tag : updates) {
            if (tag == MemoryTag.FOOD) {
                current.remove(MemoryTag.EMPTY);
                current.remove(MemoryTag.EMPTY_FOOD);
            } else if (tag == MemoryTag.EMPTY_FOOD) {
                current.remove(MemoryTag.FOOD);
            } else if (tag == MemoryTag.WATER) {
                current.remove(MemoryTag.EMPTY_WATER);
            } else if (tag == MemoryTag.EMPTY_WATER) {
                current.remove(MemoryTag.WATER);
            }
            current.add(tag);
        }
    }

    private static Set<String> encodeTags(Collection<MemoryTag> tags) {
        Set<String> encoded = new HashSet<>();
        for (MemoryTag tag : tags) encoded.add(tag.name());
        return encoded;
    }

    private static EnumSet<MemoryTag> decodeTags(Collection<String> tags) {
        EnumSet<MemoryTag> decoded = EnumSet.noneOf(MemoryTag.class);
        for (String tag : tags) {
            try {
                decoded.add(MemoryTag.valueOf(tag));
            } catch (IllegalArgumentException ignored) {
                // Ignore tags removed by a later domain/schema revision.
            }
        }
        return decoded;
    }

    private @Nullable MemoryFact findFact(MemoryCategory category, @Nullable UUID entityId,
                                           @Nullable BlockPos pos) {
        long now = npc.level().getGameTime();
        for (MemoryFact fact : npc.agentState().memory().facts(category.name())) {
            if (fact.isExpired(now)) continue;
            if (fact.position() != null
                    && !npc.level().dimension().toString().equals(fact.position().dimension())) continue;
            if (entityId != null && fact.subjectId() != null
                    && entityId.equals(fact.subjectId().value())) return fact;
            if (pos != null && fact.position() != null
                    && pos.getX() == fact.position().x()
                    && pos.getY() == fact.position().y()
                    && pos.getZ() == fact.position().z()) return fact;
        }
        return null;
    }

    private @Nullable MemoryEntry toEntry(MemoryFact fact) {
        MemoryCategory category;
        try {
            category = MemoryCategory.valueOf(fact.category());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        BlockPos pos = fact.position() == null ? null
                : new BlockPos(fact.position().x(), fact.position().y(), fact.position().z());
        UUID entityId = fact.subjectId() == null ? null : fact.subjectId().value();
        return new MemoryEntry(category, decodeTags(fact.tags()), fact.importance(),
                fact.observedAtTick(), fact.expiresAtTick(), pos, entityId);
    }

    public boolean hasThreats() {
        for (Entity entity : nearestEntities) {
            if (entity instanceof net.minecraft.world.entity.monster.Monster && entity.isAlive()) return true;
        }
        return false;
    }

    public Optional<MemoryEntry> getBest(MemoryCategory category) {
        return getBest(category, (BlockPos) null, (MemoryTag[]) null);
    }

    public Optional<MemoryEntry> getBest(MemoryCategory category, MemoryTag... tags) {
        return getBest(category, (BlockPos) null, tags);
    }

    public Optional<MemoryEntry> getBest(MemoryCategory category, BlockPos pos) {
        return getBest(category, pos, (MemoryTag[]) null);
    }

    public Optional<MemoryEntry> getBest(MemoryCategory category, @Nullable BlockPos currentPos,
                                         MemoryTag... requiredTags) {
        long now = npc.level().getGameTime();
        WorldPosition from = currentPos == null ? null : toWorldPosition(currentPos);
        MemoryFact best = null;
        double bestWeight = Double.MAX_VALUE;
        for (MemoryFact fact : npc.agentState().memory().facts(category.name())) {
            if (fact.isExpired(now)) continue;
            if (fact.position() != null
                    && !npc.level().dimension().toString().equals(fact.position().dimension())) continue;
            boolean matches = true;
            if (requiredTags != null) {
                for (MemoryTag tag : requiredTags) {
                    if (!fact.hasTag(tag.name())) {
                        matches = false;
                        break;
                    }
                }
            }
            if (!matches) continue;
            long distance = from == null || fact.position() == null
                    ? 0L : from.distanceSquared(fact.position());
            double distanceCost = distance == Long.MAX_VALUE ? 1_000_000.0 : distance;
            long age = Math.max(0L, now - fact.observedAtTick());
            double weight = distanceCost / (fact.importance() + 1.0) + age / 100.0;
            if (weight < bestWeight) {
                best = fact;
                bestWeight = weight;
            }
        }
        return Optional.ofNullable(best == null ? null : toEntry(best));
    }

    public void forgetAt(MemoryCategory category, BlockPos pos) {
        if (pos != null) npc.agentState().memory().forget(category.name(), toWorldPosition(pos));
    }

    public void forgetEntity(MemoryCategory category, UUID entityId) {
        if (entityId != null) npc.agentState().memory().forgetActor(category.name(), ActorId.fromUuid(entityId));
    }

    public List<MemoryEntry> getAllByCategory(MemoryCategory category) {
        long now = npc.level().getGameTime();
        List<MemoryEntry> result = new ArrayList<>();
        for (MemoryFact fact : npc.agentState().memory().facts(category.name())) {
            if (fact.isExpired(now)) continue;
            if (fact.position() != null
                    && !npc.level().dimension().toString().equals(fact.position().dimension())) continue;
            MemoryEntry entry = toEntry(fact);
            if (entry != null) result.add(entry);
        }
        return List.copyOf(result);
    }

    public void tick(long currentTick) {
        npc.agentState().memory().expire(currentTick);
        if (currentTick - lastScanTick > 100L) nearestEntities.clear();
    }

    public void invalidate(MemoryCategory category, BlockPos pos) {
        forgetAt(category, pos);
    }

    /** Serialize domain facts through the existing Minecraft entity NBT schema. */
    public void save(ValueOutput out) {
        npc.agentState().memory().expire(npc.level().getGameTime());
        for (MemoryCategory category : MemoryCategory.values()) {
            List<MemoryFact> working = npc.agentState().memory().facts(category.name()).stream()
                    .filter(fact -> !fact.isPersistent()).toList();
            out.putInt(category.getKey() + "_size", working.size());
            for (int i = 0; i < working.size(); i++) {
                saveFact(out, working.get(i), category.getKey() + "_" + i + "_");
            }
        }
        List<MemoryFact> persistent = new ArrayList<>();
        for (MemoryCategory category : MemoryCategory.values()) {
            for (MemoryFact fact : npc.agentState().memory().facts(category.name())) {
                if (fact.isPersistent()) persistent.add(fact);
            }
        }
        out.putInt("persistent_size", persistent.size());
        for (int i = 0; i < persistent.size(); i++) saveFact(out, persistent.get(i), "pers_" + i + "_");
    }

    private void saveFact(ValueOutput out, MemoryFact fact, String prefix) {
        MemoryEntry entry = toEntry(fact);
        if (entry == null) return;
        out.putString(prefix + "cat", entry.getCategory().name());
        long maskLow = 0L;
        long maskHigh = 0L;
        for (MemoryTag tag : entry.getTags()) {
            int ordinal = tag.ordinal();
            if (ordinal < 64) maskLow |= 1L << ordinal;
            else maskHigh |= 1L << (ordinal - 64);
        }
        out.putLong(prefix + "ml", maskLow);
        out.putLong(prefix + "mh", maskHigh);
        out.putLong(prefix + "w", entry.getWhen());
        out.putLong(prefix + "p", entry.getPosition() == null ? -1L : entry.getPosition().asLong());
        out.putInt(prefix + "i", entry.getImportance());
        out.putLong(prefix + "x", entry.getExpires());
        UUID entityId = entry.getEntityId();
        if (entityId != null) {
            out.putLong(prefix + "e_id_m", entityId.getMostSignificantBits());
            out.putLong(prefix + "e_id_l", entityId.getLeastSignificantBits());
        } else {
            out.putLong(prefix + "e_id_m", -1L);
        }
    }

    public void read(ValueInput in) {
        var domainMemory = npc.agentState().memory();
        domainMemory.clear();

        // Read legacy transient facts into the one domain store.
        for (MemoryCategory category : MemoryCategory.values()) {
            int size = Math.min(50, Math.max(0, in.getIntOr(category.getKey() + "_size", 0)));
            for (int i = 0; i < size; i++) {
                MemoryEntry entry = readEntry(in, category.getKey() + "_" + i + "_", category);
                if (entry != null) remember(entry);
            }
        }

        int persistentSize = Math.min(4096, Math.max(0, in.getIntOr("persistent_size", 0)));
        for (int i = 0; i < persistentSize; i++) {
            String categoryName = in.getStringOr("pers_" + i + "_cat", "WORLD");
            MemoryCategory category;
            try {
                category = MemoryCategory.valueOf(categoryName);
            } catch (IllegalArgumentException ignored) {
                Foreverlive.LOGGER.warn("Skipping memory fact with unknown category: {}", categoryName);
                continue;
            }
            MemoryEntry entry = readEntry(in, "pers_" + i + "_", category);
            if (entry == null) continue;
            if (entry.getEntityId() != null && entry.isPersistent()) {
                entry.setExpires(npc.level().getGameTime() + ENTITY_OBSERVATION_TTL_TICKS);
            }
            remember(entry);
        }

        // Migrate old per-entity social records into the world-level graph.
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
                        in.getLongOr(prefix + "last_tick", 0L)));
            }
        } else if (socialSchema != 0) {
            Foreverlive.LOGGER.warn("Unsupported social memory schema {}; skipping relationship data", socialSchema);
        }
        if (socialSchema == 1 && npc.level() instanceof ServerLevel serverLevel) {
            RelationshipGraphSavedData.get(serverLevel.getServer())
                    .importLegacy(npc.actorId(), restoredRelations, serverLevel.getGameTime());
        }
    }

    private WorldPosition toWorldPosition(BlockPos pos) {
        return new WorldPosition(npc.level().dimension().toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    private @Nullable MemoryEntry readEntry(ValueInput in, String prefix, MemoryCategory category) {
        long maskLow = in.getLongOr(prefix + "ml", 0L);
        long maskHigh = in.getLongOr(prefix + "mh", 0L);
        EnumSet<MemoryTag> tags = EnumSet.noneOf(MemoryTag.class);
        for (MemoryTag tag : MemoryTag.values()) {
            int ordinal = tag.ordinal();
            if (ordinal < 64 ? (maskLow & (1L << ordinal)) != 0
                    : (maskHigh & (1L << (ordinal - 64))) != 0) tags.add(tag);
        }
        long packedPosition = in.getLongOr(prefix + "p", -1L);
        BlockPos position = packedPosition == -1L ? null : BlockPos.of(packedPosition);
        long entityMost = in.getLongOr(prefix + "e_id_m", -1L);
        UUID entityId = entityMost == -1L ? null
                : new UUID(entityMost, in.getLongOr(prefix + "e_id_l", 0L));
        if (position == null && entityId == null) return null;
        return new MemoryEntry(category, tags, in.getIntOr(prefix + "i", 0),
                in.getLongOr(prefix + "w", 0L), in.getLongOr(prefix + "x", -1L), position, entityId);
    }
}
