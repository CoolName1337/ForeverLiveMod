package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.Foreverlive;
import foreverlive.modid.domain.perception.ObservedActor;
import foreverlive.modid.domain.perception.PerceptionSnapshot;
import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryTag;
import foreverlive.modid.npc.social.ServerSocialInteractionAdapter;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.BrainController;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class NpcSensors {
    private final NpcEntity npc;
    public final int SCAN_RADIUS = 7;
    public int scanBlockInterval = 20; // Блоки можно сканировать реже (раз в секунду)
    public int scanEntityInterval = 10; // Сущности — раз в полсекунды

    public NpcSensors(NpcEntity npc){
        this.npc = npc;
    }

    public void senseWorld(){
        // Важно: проверяем фазы раздельно, чтобы не делать всё в один тик
        if (BrainController.isPhase(npc, scanEntityInterval))
            senseEntities();
        if (BrainController.isPhase(npc, scanBlockInterval))
            senseBlocks();

    }

    public void senseEntities(){
        int effectiveRadius = SCAN_RADIUS;

        // Если Григорий спит, он слышит только в радиусе 3 блоков
        if (npc.getPose() == Pose.SLEEPING) {
            effectiveRadius = 3;
        }

        AABB searchBox = npc.getBoundingBox().inflate(effectiveRadius);

        // Получаем список. Minecraft внутри использует быстрый поиск по секциям чанков.
        List<Entity> entities = npc.level().getEntitiesOfClass(
                Entity.class,
                searchBox,
                e -> e != npc && e.isAlive()
        );

        if (entities.isEmpty()) {
            npc.memory.updateL0(Collections.emptyList());
            npc.agentState().updatePerception(PerceptionSnapshot.emptyAt(npc.level().getGameTime()));
            return;
        }

        // Вместо стримов: если сущностей мало, берем всех. Если много — фильтруем вручную.
        if (entities.size() > 24) {
            entities.sort(Comparator.comparingDouble(npc::distanceToSqr));
            entities = entities.subList(0, 20);
        }

        // Preserve the previous observation set before publishing this perception pass.
        // A newly perceived NPC is a meeting event; staying in range does not
        // generate a new event every sensor tick.
        java.util.Set<ActorId> previouslyObserved = npc.agentState().perception().actors().stream()
                .map(ObservedActor::id)
                .collect(java.util.stream.Collectors.toSet());

        npc.memory.updateL0(entities);
        updateDomainPerception(entities);

        for (Entity e : entities) {
            if (e instanceof Monster) {
                npc.memory.rememberEntity(MemoryCategory.ENTITIES, e.blockPosition(), e.getUUID(), MemoryTag.THREAT);
            } else if (e instanceof ItemEntity item) {
                // Если это бутылка воды или еда — помечаем специально
                if (isUsefulItem(item.getItem())) {
                    if (item.getItem().is(Items.POTION)) {
                        npc.memory.rememberEntity(MemoryCategory.DROP, e.blockPosition(), e.getUUID(), MemoryTag.ITEM, MemoryTag.WATER);
                    } else if (item.getItem().has(DataComponents.FOOD)) {
                        npc.memory.rememberEntity(MemoryCategory.DROP, e.blockPosition(), e.getUUID(), MemoryTag.ITEM, MemoryTag.FOOD);
                    }
                }
            } else if (e instanceof NpcEntity otherNpc) {
                npc.memory.rememberEntity(MemoryCategory.SOCIAL, e.blockPosition(), e.getUUID(), MemoryTag.NPC);
                if (!previouslyObserved.contains(otherNpc.actorId())
                        && npc.level() instanceof ServerLevel serverLevel) {
                    ServerSocialInteractionAdapter.recordMeeting(serverLevel, npc, otherNpc);
                }
            }
        }
    }
    private void updateDomainPerception(List<Entity> entities) {
        List<ObservedActor> observations = new java.util.ArrayList<>(Math.min(entities.size(), PerceptionSnapshot.MAX_ACTORS));
        String dimension = npc.level().dimension().toString();
        for (Entity entity : entities) {
            java.util.Set<String> capabilities = new java.util.HashSet<>(4);
            capabilities.add("entity");
            if (entity instanceof LivingEntity) capabilities.add("living");
            if (entity instanceof Monster) capabilities.add("hostile");
            if (entity instanceof Player) capabilities.add("player");
            if (entity instanceof NpcEntity) capabilities.add("social-participant");
            if (entity instanceof ItemEntity item) {
                capabilities.add("item");
                if (item.getItem().has(DataComponents.FOOD)) capabilities.add("food");
                if (item.getItem().is(Items.POTION)) capabilities.add("drink");
            }
            ActorId actorId = entity instanceof NpcEntity otherNpc ? otherNpc.actorId() : ActorId.fromUuid(entity.getUUID());
            BlockPos pos = entity.blockPosition();
            observations.add(new ObservedActor(actorId,
                    new WorldPosition(dimension, pos.getX(), pos.getY(), pos.getZ()),
                    npc.distanceToSqr(entity), capabilities));
        }
        npc.agentState().updatePerception(new PerceptionSnapshot(npc.level().getGameTime(), observations));
    }

    private boolean isUsefulItem(ItemStack stack) {
        return stack.is(Items.POTION) || stack.has(DataComponents.FOOD);
    }
    private void senseBlocks() {
        BlockPos eyePos = npc.blockPosition();
        ServerLevel world = (ServerLevel) npc.level();

        // 1. POI (Кровати)
        world.getPoiManager().getInSquare(type -> type.is(PoiTypes.HOME), eyePos, SCAN_RADIUS, PoiManager.Occupancy.ANY)
                .forEach(poi -> npc.memory.rememberBlock(MemoryCategory.REST, poi.getPos().immutable(), MemoryTag.BED));

        // Sample nearby terrain for natural water sources. Randomized samples avoid a costly
        // full-volume scan for every NPC while still letting moving NPCs discover water.
        for (int sample = 0; sample < 16; sample++) {
            int x = eyePos.getX() + npc.getRandom().nextInt(SCAN_RADIUS * 2 + 1) - SCAN_RADIUS;
            int y = eyePos.getY() + npc.getRandom().nextInt(5) - 2;
            int z = eyePos.getZ() + npc.getRandom().nextInt(SCAN_RADIUS * 2 + 1) - SCAN_RADIUS;
            BlockPos candidate = new BlockPos(x, y, z);
            var fluid = world.getFluidState(candidate);
            if (fluid.is(FluidTags.WATER) && fluid.isSource()) {
                npc.memory.rememberBlock(MemoryCategory.BLOCKS, candidate, MemoryTag.WATER);
            }
        }

        // Discover natural food sources with a bounded sample budget instead of scanning
        // every block in the surrounding volume on every perception pass.
        for (int sample = 0; sample < 32; sample++) {
            int x = eyePos.getX() + npc.getRandom().nextInt(SCAN_RADIUS * 2 + 1) - SCAN_RADIUS;
            int y = eyePos.getY() + npc.getRandom().nextInt(7) - 3;
            int z = eyePos.getZ() + npc.getRandom().nextInt(SCAN_RADIUS * 2 + 1) - SCAN_RADIUS;
            BlockPos candidate = new BlockPos(x, y, z);
            var state = world.getBlockState(candidate);
            if (state.is(Blocks.SWEET_BERRY_BUSH)) {
                if (state.getValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE) >= 2) {
                    npc.memory.rememberBlockObservation(MemoryCategory.BLOCKS, candidate, 12_000L,
                            MemoryTag.BERRY_BUSH, MemoryTag.FOOD);
                } else {
                    // A bush is a known plant, not an available food source until it is ripe.
                    npc.memory.forgetAt(MemoryCategory.BLOCKS, candidate);
                    npc.memory.rememberBlock(MemoryCategory.BLOCKS, candidate, MemoryTag.BERRY_BUSH);
                }
            }
        }

        // Discover cultivated wheat using the same bounded perception budget as natural food.
        for (int sample = 0; sample < 32; sample++) {
            int x = eyePos.getX() + npc.getRandom().nextInt(SCAN_RADIUS * 2 + 1) - SCAN_RADIUS;
            int y = eyePos.getY() + npc.getRandom().nextInt(7) - 3;
            int z = eyePos.getZ() + npc.getRandom().nextInt(SCAN_RADIUS * 2 + 1) - SCAN_RADIUS;
            BlockPos candidate = new BlockPos(x, y, z);
            var state = world.getBlockState(candidate);
            if (state.is(Blocks.FARMLAND)) {
                npc.memory.rememberBlockObservation(MemoryCategory.BLOCKS, candidate, 12_000L, MemoryTag.FARMLAND);
            } else if (state.is(Blocks.WHEAT)) {
                if (state.getValue(net.minecraft.world.level.block.CropBlock.AGE) >= 7) {
                    npc.memory.rememberBlockObservation(MemoryCategory.BLOCKS, candidate, 12_000L,
                            MemoryTag.CROP, MemoryTag.RIPE_CROP, MemoryTag.FOOD);
                } else {
                    npc.memory.rememberBlockObservation(MemoryCategory.BLOCKS, candidate, 12_000L, MemoryTag.CROP);
                }
            }
        }

        // 2. Block entities that are not represented by POI data.
        int chunkMinX = (eyePos.getX() - SCAN_RADIUS) >> 4;
        int chunkMaxX = (eyePos.getX() + SCAN_RADIUS) >> 4;
        int chunkMinZ = (eyePos.getZ() - SCAN_RADIUS) >> 4;
        int chunkMaxZ = (eyePos.getZ() + SCAN_RADIUS) >> 4;

        for (int x = chunkMinX; x <= chunkMaxX; x++) {
            for (int z = chunkMinZ; z <= chunkMaxZ; z++) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;

                // Вместо .values() используем прямой перебор Map, если возможно,
                // либо обычный for-each, который в новых Java неплохо оптимизируется.
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    BlockPos pos = be.getBlockPos();

                    // Простая проверка дистанции (без корня)
                    int dx = eyePos.getX() - pos.getX();
                    int dz = eyePos.getZ() - pos.getZ();
                    if ((dx * dx + dz * dz) <= (SCAN_RADIUS * SCAN_RADIUS)) {
                        if (be instanceof ChestBlockEntity) {
                            // Важно: передаем immutable, чтобы не хранить ссылку на мутабельный объект
                            npc.memory.rememberBlock(MemoryCategory.BLOCKS, pos.immutable(), MemoryTag.CHEST);
                        }
                    }
                }
            }
        }
    }
}