package foreverlive.modid.entities;

import foreverlive.modid.Foreverlive;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.agent.AgentPersonality;
import foreverlive.modid.domain.agent.PersonalityTrait;
import foreverlive.modid.domain.agent.AttributeType;
import foreverlive.modid.domain.agent.SkillType;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryTag;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.npc.*;
import foreverlive.modid.npc.components.proccessing.NpcBrain;
import foreverlive.modid.npc.components.memory.NpcMemory;
import foreverlive.modid.npc.components.proccessing.NpcSensors;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class NpcEntity extends PathfinderMob {
    private static final List<String> NAMES = List.of("Small Dickenson", "Remi Rat", "Harry Sex", "Peter Tvar", "Sigma Shitfun", "Dick Sucker");
    private static final float DOMAIN_TIME_UNITS_PER_MINECRAFT_TICK = 0.013888f;
    public static final int NEEDS_UPDATE_PER_TICK = 20;
    private final foreverlive.modid.domain.agent.AgentState agentState =
            new foreverlive.modid.domain.agent.AgentState(ActorId.random());

    private BlockPos targetPos;
    private Entity cachedLookTarget;

    public final NpcBrain brain = new NpcBrain(this);
    public final NpcMemory memory = new NpcMemory(this);
    private final NpcSensors sensors = new NpcSensors(this);
    public final AgentPersonality personality = agentState.personality();
    public final NpcSyncTracker syncTracker = new NpcSyncTracker(this);
    private final SimpleContainer inventory = new SimpleContainer(27);

    private static final EntityDataAccessor<String> NPC_NAME =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SKIN_INDEX =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);

    /** Stable domain identity, distinct from the Minecraft entity UUID. */
    public ActorId actorId() { return agentState.id(); }
    /** Access to the Minecraft-independent agent aggregate for adapters. */
    public AgentState agentState() { return agentState; }

    public SimpleContainer getInventory(){
        return inventory;
    }

    public float getNeedThreshold(NeedType type){
        var need = agentState.getNeed(type.id());
        return need != null ? need.getThreshold() : 1f;
    }
    public float getNeedScore(NeedType type){
        var need = agentState.getNeed(type.id());
        return (need != null) ? need.getScore() : 0f;
    }
    public float getNeedValue(NeedType type) {
        var need = agentState.getNeed(type.id());
        return need != null ? need.getValue() : 0f;
    }
    public void setNeedValue(NeedType type, float val) {
        var need = agentState.getNeed(type.id());
        if (need != null)
            need.setValue(val);

        if(!this.level().isClientSide())
            syncTracker.checkNeedThreshold(type, val);
    }

    public String getNpcName() {
        return this.entityData.get(NPC_NAME);
    }

    public void setNpcName(String name) {
        this.entityData.set(NPC_NAME, name);
    }

    public int getSkinIndex() {
        return this.entityData.get(SKIN_INDEX);
    }

    public void setSkinIndex(int index) {
        this.entityData.set(SKIN_INDEX, index);
    }

    public NpcEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        initFromConfig();
        ensureNeedsInitialized();
    }

    @Override
    public SpawnGroupData finalizeSpawn(@Nullable ServerLevelAccessor world, @Nullable DifficultyInstance difficulty, @Nullable EntitySpawnReason spawnReason, @Nullable SpawnGroupData spawnGroupData) {
        spawnGroupData = super.finalizeSpawn(world, difficulty, spawnReason, spawnGroupData);

        generateRandomProfile();

        return spawnGroupData;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NonNull Builder builder) {
        super.defineSynchedData(builder);
        // Регистрируем дефолтные значения
        builder.define(NPC_NAME, "Григорий");
        builder.define(SKIN_INDEX, 0);
    }

    private void generateRandomProfile() {
        setNpcName(NAMES.get(random.nextInt(NAMES.size())));
        setSkinIndex(random.nextInt(5));
        setCustomName(Component.literal(getNpcName()));
    }

    private void initFromConfig(){
        var config = Foreverlive.CONFIG;

        if(config != null && config.needs != null){
            config.needs.forEach((type, settings) -> {
                agentState.configureNeed(type.id(), new foreverlive.modid.domain.agent.NeedState(
                        settings.priority,
                        settings.threshold + (getRandom().nextFloat() * 10),
                        settings.decay,
                        type.isPersistent()
                ));
            });
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FOLLOW_RANGE, 64.0)
                .add(Attributes.ARMOR, 2.0)
                .add(Attributes.ATTACK_DAMAGE, 1)
                .add(Attributes.ATTACK_KNOCKBACK, 0.5);
    }

    @Override
    public void addAdditionalSaveData(@NonNull ValueOutput valueOutput){
        super.addAdditionalSaveData(valueOutput);

        memory.save(valueOutput);
        brain.save(valueOutput);
        savePersonality(valueOutput);
        valueOutput.putString("agent_id", agentState.id().toString());

        for (NeedType type : NeedType.values()) {
            var need = agentState.getNeed(type.id());
            if (need != null) valueOutput.putFloat(type.id().value(), need.getValue());
        }


        if(targetPos != null)
            valueOutput.putLong("target_pos", targetPos.asLong());

        valueOutput.putString("npc_name", getNpcName());
        valueOutput.putInt("npc_skin_index", getSkinIndex());
    }
    @Override
    public void readAdditionalSaveData(@NonNull ValueInput valueInput){
        super.readAdditionalSaveData(valueInput);

        memory.read(valueInput);
        String savedActorId = valueInput.getStringOr("agent_id", "");
        if (!savedActorId.isBlank()) {
            try {
                agentState.restoreIdentity(ActorId.parse(savedActorId));
            } catch (IllegalArgumentException ignored) {
                Foreverlive.LOGGER.warn("Ignoring invalid persisted agent identity for NPC {}", getUUID());
            }
        }
        brain.load(valueInput);
        loadPersonality(valueInput);

        for (NeedType type : NeedType.values()){
            float savedValue = valueInput.getFloatOr(type.id().value(), 100f);

            if(agentState.getNeed(type.id()) != null)
                agentState.getNeed(type.id()).setValue(savedValue);
            else
                agentState.configureNeed(type.id(), new foreverlive.modid.domain.agent.NeedState(1, 40, 1, type.isPersistent(), savedValue));
        }

        long posLong = valueInput.getLongOr("target_pos", -1L);
        if (posLong != -1L) {
            this.targetPos = BlockPos.of(posLong);
        }

        setNpcName(valueInput.getStringOr("npc_name", "Greg"));
        setSkinIndex(valueInput.getIntOr("npc_skin_index", 0));
    }

    /**
     * Minecraft NBT is an infrastructure concern; the personality aggregate stays pure domain state.
     * Need values are serialized by their domain identifier at the Minecraft persistence boundary.
     */
    private void savePersonality(ValueOutput out) {
        out.putFloat("m", personality.getMood());
        long traitMask = 0L;
        for (PersonalityTrait trait : personality.getTraits()) {
            traitMask |= (1L << trait.ordinal());
        }
        out.putLong("t", traitMask);
        for (int i = 0; i < AttributeType.values().length; i++) {
            out.putFloat("a_" + i, personality.getAttribute(AttributeType.values()[i]));
        }
        for (int i = 0; i < SkillType.values().length; i++) {
            out.putFloat("s_" + i, personality.getSkill(SkillType.values()[i]));
        }
    }

    private void loadPersonality(ValueInput in) {
        personality.setMood(in.getFloatOr("m", 50.0f));
        long traitMask = in.getLongOr("t", 0L);
        for (PersonalityTrait trait : PersonalityTrait.values()) {
            if ((traitMask & (1L << trait.ordinal())) != 0L) {
                personality.addTrait(trait);
            }
        }
        for (int i = 0; i < AttributeType.values().length; i++) {
            personality.setAttribute(AttributeType.values()[i], in.getFloatOr("a_" + i, 0.0f));
        }
        for (int i = 0; i < SkillType.values().length; i++) {
            personality.setSkill(SkillType.values()[i], in.getFloatOr("s_" + i, 0.0f));
        }
    }

    private void ensureNeedsInitialized() {
        for (NeedType type : NeedType.values()) {
            agentState.configureNeedIfAbsent(type.id(), () -> new foreverlive.modid.domain.agent.NeedState(1.0f, 40.0f, 1.0f, type.isPersistent()));
        }
    }
    @Override
    public @NonNull InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!player.level().isClientSide()) {
            StringBuilder status = new StringBuilder("§6NPC [" + this.getNpcName() + "]§r: ");

            for (NeedType type : NeedType.values()) {
                var need = agentState.getNeed(type.id());
                if (need != null) status.append(type).append(": ")
                        .append(String.format("%.1f", need.getValue())).append(" | ");
            }
            status.append("Nearest entities: \n");
            status.append(memory.nearestEntities.size());
            status.append("Best block: \n");
            status.append(memory.getBest(MemoryCategory.BLOCKS, MemoryTag.CHEST));
            player.sendSystemMessage(Component.literal(status.toString()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        // Inventory mutations and item removal are authoritative server operations.
        if (!level().isClientSide()) {
            pickUpItems();
        }
    }
    public void pickUpItems() {
        // Ищем предметы в радиусе 1.5 блоков (чтобы не пылесосило через стены)
        List<ItemEntity> items = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(1.5, 1.0, 1.5));

        for (ItemEntity itemEntity : items) {
            ItemStack stack = itemEntity.getItem();

            // Пытаемся засунуть в наш кастомный инвентарь
            ItemStack remainder = inventory.addItem(stack); // Метод addItem должен быть в твоем классе инвентаря

            if (remainder.isEmpty()) {
                itemEntity.discard(); // Подобрали всё
                playSound(SoundEvents.ITEM_PICKUP, 0.5f, 1.5f);
            } else {
                itemEntity.setItem(remainder); // Если инвентарь забит, часть останется на земле
            }
        }
    }

    // дал пизды
    public boolean doHurtTarget(Entity target){
        if(level() instanceof ServerLevel serverLevel)
            return super.doHurtTarget(serverLevel, target);
        return false;
    }

    // получил пизды
    @Override
    protected void actuallyHurt(ServerLevel level, DamageSource source, float amount) {
        super.actuallyHurt(level, source, amount);

        // Если это не урон от падения или голода, а реально кто-то втащил
        if (source.getEntity() != null) {
            // Мгновенно пробуждаем мозг, не дожидаясь фазы в 5 тиков
            this.sensors.senseEntities();

            this.brain.reThink();
            // Можно добавить звук возмущения
            // this.playSound(SoundEvents.VILLAGER_HURT, 1.0f, 1.0f);
        }
    }
    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) return;
        // Нужды тикают сами по себе
        this.updateNeeds();
        // Sync
        this.syncTracker.tickSync();

        // Частота скана указана внутри
        this.sensors.senseWorld();

        this.brain.tick(); // <- тут updateBehavior() + think()

        // Память чистит старые записи
        if(isPhase(200)){
            this.memory.tick(this.level().getGameTime());
        }
    }
    public boolean isPhase(int interval) {
        // Используем ID сущности как оффсет, чтобы Григории тикали в разные моменты
        return BrainController.isPhase (this, interval);
    }

    private void updateNeeds() {
        // Тикаем по фазе, чтобы не грузить проц
        if ((this.tickCount + this.getId()) % NEEDS_UPDATE_PER_TICK != 0) return;

        agentState.advanceNeeds(NEEDS_UPDATE_PER_TICK * DOMAIN_TIME_UNITS_PER_MINECRAFT_TICK);

        // Synchronization is infrastructure; the domain aggregate owns the actual need evolution.
        for (NeedType type : NeedType.values()) {
            var need = agentState.getNeed(type.id());
            if (need != null && need.decaysOverTime()) {
                syncTracker.checkNeedThreshold(type, need.getValue());
            }
        }
    }
}
