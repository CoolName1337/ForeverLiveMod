package foreverlive.modid.entities;

import foreverlive.modid.Foreverlive;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.npc.exploration.ExplorationActionPort;
import foreverlive.modid.npc.actions.ItemCollectionActionPort;
import foreverlive.modid.npc.actions.ConstructionActionPort;
import foreverlive.modid.npc.actions.TransportActionPort;
import foreverlive.modid.npc.actions.HarvestBerryBushActionPort;
import foreverlive.modid.npc.actions.TakeFoodFromContainerActionPort;
import foreverlive.modid.npc.actions.EatFoodActionPort;
import foreverlive.modid.npc.actions.RestroomActionPort;
import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionRuntime;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.DecisionTrace;
import foreverlive.modid.domain.observability.SimulationObservability;
import foreverlive.modid.domain.observability.SimulationEventType;
import foreverlive.modid.npc.observability.ServerSimulationObservability;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.agent.AgentPersonality;
import foreverlive.modid.domain.economy.resource.ResourceStore;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.npc.economy.InventoryResourceStore;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryTag;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.npc.*;
import foreverlive.modid.npc.components.proccessing.NpcBrain;
import foreverlive.modid.npc.components.memory.NpcMemory;
import foreverlive.modid.npc.persistence.AgentStatePersistenceAdapter;
import foreverlive.modid.npc.persistence.AgentPlanningPersistenceAdapter;
import foreverlive.modid.npc.production.WoodcuttingProcess;
import foreverlive.modid.npc.actions.BehaviorActionPort;
import foreverlive.modid.npc.production.WoodcuttingActionPort;
import foreverlive.modid.npc.social.ServerSocialInteractionAdapter;
import foreverlive.modid.npc.social.SocializeActionPort;
import foreverlive.modid.npc.social.SocialRequestService;
import foreverlive.modid.npc.components.proccessing.NpcSensors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

public class NpcEntity extends PathfinderMob implements AgentActionRuntime {
    private static final List<String> NAMES = List.of("Small Dickenson", "Remi Rat", "Harry Sex", "Peter Tvar", "Sigma Shitfun", "Dick Sucker");
    private static final float DOMAIN_TIME_UNITS_PER_MINECRAFT_TICK = 0.013888f;
    public static final int NEEDS_UPDATE_PER_TICK = 20;
    private final AgentStatePersistenceAdapter agentPersistence = new AgentStatePersistenceAdapter();
    private final AgentPlanningPersistenceAdapter planningPersistence = new AgentPlanningPersistenceAdapter();
    private final AgentState agentState = new AgentState(ActorId.random());

    private BlockPos targetPos;
    private Entity cachedLookTarget;

    public final NpcBrain brain = new NpcBrain(this);
    public final NpcMemory memory = new NpcMemory(this);
    private final NpcSensors sensors = new NpcSensors(this);
    public final AgentPersonality personality = agentState.personality();
    public final NpcSyncTracker syncTracker = new NpcSyncTracker(this);
    private final SimpleContainer inventory = new SimpleContainer(27);
    private final WoodcuttingProcess woodcuttingProcess = new WoodcuttingProcess(this);
    private final AgentActionDispatcher actionDispatcher = new AgentActionDispatcher();
    private final WoodcuttingActionPort woodcuttingActionPort = new WoodcuttingActionPort(this, actionDispatcher);
    private final ExplorationActionPort explorationActionPort = new ExplorationActionPort(this, actionDispatcher);
    private final ExplorationActionPort foodSearchActionPort =
            new ExplorationActionPort(this, actionDispatcher, ActionType.SEARCH_FOR_FOOD);
    private final SocializeActionPort socializeActionPort = new SocializeActionPort(this, actionDispatcher);
    private final ItemCollectionActionPort foodCollectionActionPort =
            new ItemCollectionActionPort(this, actionDispatcher, ActionType.COLLECT_FOOD, true);
    private final ItemCollectionActionPort drinkCollectionActionPort =
            new ItemCollectionActionPort(this, actionDispatcher, ActionType.COLLECT_DRINK, false);
    private final HarvestBerryBushActionPort berryHarvestActionPort =
            new HarvestBerryBushActionPort(this, actionDispatcher);
    private final TakeFoodFromContainerActionPort takeFoodFromContainerActionPort =
            new TakeFoodFromContainerActionPort(this, actionDispatcher);
    private final EatFoodActionPort eatFoodActionPort = new EatFoodActionPort(this, actionDispatcher);
    private final BehaviorActionPort drinkBehaviorPort = new BehaviorActionPort(this, actionDispatcher, NeedType.THIRST, ActionType.DRINK);
    private final RestroomActionPort restroomActionPort = new RestroomActionPort(this, actionDispatcher);
    private final BehaviorActionPort sleepBehaviorPort = new BehaviorActionPort(this, actionDispatcher, NeedType.SLEEP, ActionType.SLEEP);
    private final BehaviorActionPort safetyBehaviorPort = new BehaviorActionPort(this, actionDispatcher, NeedType.SAFETY, ActionType.DEFEND);
    private final BehaviorActionPort idleBehaviorPort = new BehaviorActionPort(this, actionDispatcher, NeedType.IDLE, ActionType.IDLE);
    private final ConstructionActionPort shelterConstructionPort = new ConstructionActionPort(this, actionDispatcher, ActionType.BUILD_SHELTER);
    private final ConstructionActionPort campfireConstructionPort = new ConstructionActionPort(this, actionDispatcher, ActionType.BUILD_CAMPFIRE);
    private final TransportActionPort transportActionPort = new TransportActionPort(this, actionDispatcher);
    private final foreverlive.modid.npc.actions.FarmCropsActionPort farmCropsActionPort =
            new foreverlive.modid.npc.actions.FarmCropsActionPort(this, actionDispatcher);
    private AgentAction activeRuntimeAction;
    {
        actionDispatcher.register(ActionType.WOODCUT, woodcuttingActionPort);
        actionDispatcher.register(ActionType.EXPLORE, explorationActionPort);
        actionDispatcher.register(ActionType.SEARCH_FOR_FOOD, foodSearchActionPort);
        actionDispatcher.register(ActionType.SOCIALIZE, socializeActionPort);
        actionDispatcher.register(ActionType.COLLECT_FOOD, foodCollectionActionPort);
        actionDispatcher.register(ActionType.COLLECT_DRINK, drinkCollectionActionPort);
        actionDispatcher.register(ActionType.GATHER_BERRIES, berryHarvestActionPort);
        actionDispatcher.register(ActionType.TAKE_FOOD_FROM_CONTAINER, takeFoodFromContainerActionPort);
        actionDispatcher.register(ActionType.EAT_FOOD, eatFoodActionPort);
        actionDispatcher.register(ActionType.DRINK, drinkBehaviorPort);
        actionDispatcher.register(ActionType.RESTROOM, restroomActionPort);
        actionDispatcher.register(ActionType.SLEEP, sleepBehaviorPort);
        actionDispatcher.register(ActionType.DEFEND, safetyBehaviorPort);
        actionDispatcher.register(ActionType.IDLE, idleBehaviorPort);
        actionDispatcher.register(ActionType.BUILD_SHELTER, shelterConstructionPort);
        actionDispatcher.register(ActionType.BUILD_CAMPFIRE, campfireConstructionPort);
        actionDispatcher.register(ActionType.TRANSPORT, transportActionPort);
        actionDispatcher.register(ActionType.FARM_CROPS, farmCropsActionPort);
    }
    private boolean observabilityRegistered;
    private boolean deathReported;
    private DecisionTrace lastObservedDecisionTrace;
    private final ResourceStore resourceStore = new InventoryResourceStore(
            inventory,
            () -> !level().isClientSide(),
            snapshot -> {
                if (level() instanceof ServerLevel serverLevel) {
                    ServerSimulationObservability.get(serverLevel).observeAgent(
                            agentState, getNpcName(), serverLevel.getGameTime(), snapshot);
                }
            });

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

    /**
     * Server-authoritative economic view of this NPC's physical inventory.
     * Call only from the logical server thread.
     */
    public ResourceStore resourceStore() {
        return resourceStore;
    }

    /** Starts woodcutting only for the currently dispatched WOODCUT action. */
    public void startWoodcutting(AgentAction action, Runnable onCompleted, Consumer<String> onFailed) {
        startWoodcutting(action, onCompleted, onFailed, ResourceBundle.empty());
    }

    public void startWoodcutting(AgentAction action, Runnable onCompleted, Consumer<String> onFailed,
                                 ResourceBundle expectedOutput) {
        if (action == null || action.status() != AgentAction.Status.RUNNING
                || !ActionType.WOODCUT.equals(action.type()) || !actorId().equals(action.actorId())) {
            throw new IllegalStateException("Woodcutting requires this NPC's running WOODCUT action");
        }
        woodcuttingProcess.start(onCompleted, onFailed, expectedOutput);
    }

    /** Collect the contract's exact item output from freshly harvested block drops. */
    public boolean collectWorkOutput(AgentAction action, ResourceBundle expectedOutput) {
        if (expectedOutput == null || expectedOutput.isEmpty()) return true;
        if (!(level() instanceof ServerLevel serverLevel)) return false;
        for (var entry : expectedOutput.amounts().entrySet()) {
            long remaining = entry.getValue();
            for (ItemEntity drop : serverLevel.getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(8.0))) {
                if (!drop.isAlive() || !new ResourceId(BuiltInRegistries.ITEM.getKey(drop.getItem().getItem()).toString()).equals(entry.getKey())) continue;
                int offered = (int) Math.min(remaining, drop.getItem().getCount());
                if (offered <= 0) continue;
                var stack = drop.getItem().copy();
                stack.setCount(offered);
                var remainder = inventory.addItem(stack);
                int inserted = offered - remainder.getCount();
                if (inserted > 0) {
                    drop.getItem().shrink(inserted);
                    remaining -= inserted;
                    inventory.setChanged();
                }
                if (drop.getItem().isEmpty()) drop.discard();
                if (remaining == 0L) break;
            }
            if (remaining > 0L) return false;
        }
        return resourceStore.snapshot().contains(expectedOutput);
    }

    public boolean isWoodcuttingActive() {
        return woodcuttingProcess.isActive();
    }

    /** Ticked only by the registered WOODCUT action executor. */
    public void tickWoodcuttingProcess(AgentAction action) {
        if (activeRuntimeAction == action && action.status() == AgentAction.Status.RUNNING
                && ActionType.WOODCUT.equals(action.type())) woodcuttingProcess.tick();
    }

    public boolean startAction(AgentAction action, long now, String reason) {
        if (activeRuntimeAction != null && activeRuntimeAction.status() == AgentAction.Status.RUNNING) return false;
        boolean dispatched = actionDispatcher.start(action, now, reason);
        if (!dispatched) {
            if (action.status() == AgentAction.Status.FAILED) {
                recordActionEvent(action, SimulationEventType.ACTION_FAILED, now, action.explanation());
            }
            return false;
        }
        if (action.status() != AgentAction.Status.RUNNING) {
            SimulationEventType eventType = action.status() == AgentAction.Status.FAILED
                    ? SimulationEventType.ACTION_FAILED : null;
            if (eventType != null) recordActionEvent(action, eventType, now, action.explanation());
            return false;
        }
        activeRuntimeAction = action;
        recordActionEvent(action, SimulationEventType.ACTION_STARTED, now, action.explanation());
        return true;
    }

    @Override
    public boolean start(AgentAction action, long now, String reason) {
        return startAction(action, now, reason);
    }

    public boolean isIdleActionRunning() {
        return activeRuntimeAction != null
                && activeRuntimeAction.status() == AgentAction.Status.RUNNING
                && ActionType.IDLE.equals(activeRuntimeAction.type());
    }

    public boolean hasRunningAction() {
        return activeRuntimeAction != null && activeRuntimeAction.status() == AgentAction.Status.RUNNING;
    }

    @Override
    public void tick(AgentAction action, long now) {
        if (activeRuntimeAction != action) return;
        if (action.status() == AgentAction.Status.RUNNING) actionDispatcher.tick(action, now);
        if (action.status() != AgentAction.Status.RUNNING) {
            SimulationEventType eventType = switch (action.status()) {
                case COMPLETED -> SimulationEventType.ACTION_COMPLETED;
                case FAILED -> SimulationEventType.ACTION_FAILED;
                case CANCELLED -> SimulationEventType.ACTION_CANCELLED;
                default -> null;
            };
            if (eventType != null) recordActionEvent(action, eventType, now, action.explanation());
            if (ActionType.EXPLORE.equals(action.type())) {
                NeedState curiosity = agentState.getNeed(foreverlive.modid.domain.agent.NeedId.EXPLORE);
                if (curiosity != null) {
                    if (action.status() == AgentAction.Status.COMPLETED) curiosity.setValue(100.0f);
                    else if (action.status() == AgentAction.Status.FAILED) curiosity.setValue(85.0f);
                }
            }
            activeRuntimeAction = null;
        }
    }

    public void tickRuntimeAction(long now) {
        AgentAction action = activeRuntimeAction;
        if (action != null) tick(action, now);
    }

    @Override
    public void cancel(AgentAction action, long now, String reason) {
        if (activeRuntimeAction != action) return;
        if (action.status() == AgentAction.Status.RUNNING) {
            actionDispatcher.cancel(action, now, reason);
            recordActionEvent(action, SimulationEventType.ACTION_CANCELLED, now, reason);
        }
        activeRuntimeAction = null;
    }

    private void recordActionEvent(AgentAction action, SimulationEventType type, long now, String summary) {
        if (level() instanceof ServerLevel serverLevel) {
            ServerSimulationObservability.get(serverLevel).eventJournal().append(
                    now, actorId(), type, action.type().value(), summary);
        }
    }

    public void stopActiveAction(long now, String reason) {
        AgentAction action = activeRuntimeAction;
        if (action != null) cancel(action, now, reason);
    }

    public void stopWoodcutting(AgentAction action) {
        if (action != null && ActionType.WOODCUT.equals(action.type())
                && actorId().equals(action.actorId())) woodcuttingProcess.stop();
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
                        type.decaysOverTime()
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
        ContainerHelper.saveAllItems(valueOutput, inventory.getItems());
        agentPersistence.save(agentState, valueOutput);
        planningPersistence.save(agentState, valueOutput);


        if(targetPos != null)
            valueOutput.putLong("target_pos", targetPos.asLong());

        valueOutput.putString("npc_name", getNpcName());
        valueOutput.putInt("npc_skin_index", getSkinIndex());
    }
    @Override
    public void readAdditionalSaveData(@NonNull ValueInput valueInput){
        super.readAdditionalSaveData(valueInput);

        // Restore the persistent domain identity before migrating any legacy social records.
        agentPersistence.load(agentState, valueInput, NeedType.values());
        planningPersistence.load(agentState, valueInput);
        memory.read(valueInput);
        brain.load(valueInput);
        ContainerHelper.loadAllItems(valueInput, inventory.getItems());

        long posLong = valueInput.getLongOr("target_pos", -1L);
        if (posLong != -1L) {
            this.targetPos = BlockPos.of(posLong);
        }

        setNpcName(valueInput.getStringOr("npc_name", "Greg"));
        setSkinIndex(valueInput.getIntOr("npc_skin_index", 0));
    }

    private void ensureNeedsInitialized() {
        for (NeedType type : NeedType.values()) {
            agentState.configureNeedIfAbsent(type.id(), () -> new foreverlive.modid.domain.agent.NeedState(1.0f, 40.0f, 1.0f, type.decaysOverTime()));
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
            ServerSocialInteractionAdapter.recordAttack(level, this, source.getEntity());
            // Мгновенно пробуждаем мозг, не дожидаясь фазы в 5 тиков
            this.sensors.senseEntities();

            this.brain.reThink();
            // Можно добавить звук возмущения
            // this.playSound(SoundEvents.VILLAGER_HURT, 1.0f, 1.0f);
        }
    }
    @Override
    public void die(DamageSource damageSource) {
        if (!deathReported && !level().isClientSide() && level() instanceof ServerLevel serverLevel) {
            deathReported = true;
            stopActiveAction(serverLevel.getGameTime(), "NPC died; active action was terminated");
            ServerSimulationObservability.get(serverLevel).removeAgent(agentState.id(), serverLevel.getGameTime(), true);
            observabilityRegistered = false;
        }
        super.die(damageSource);
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (observabilityRegistered && this.level() instanceof ServerLevel serverLevel) {
            ServerSimulationObservability.get(serverLevel)
                    .removeAgent(agentState.id(), serverLevel.getGameTime());
            observabilityRegistered = false;
        }
        super.remove(reason);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) return;

        ServerLevel serverLevel = (ServerLevel) this.level();
        SimulationObservability observability = ServerSimulationObservability.get(serverLevel);
        long gameTime = serverLevel.getGameTime();
        if (!observabilityRegistered) {
            observability.observeAgent(agentState, getNpcName(), gameTime);
            observabilityRegistered = true;
        }

        // Domain changes publish snapshots; the read model never polls all agents.
        if (this.updateNeeds()) {
            observability.observeAgent(agentState, getNpcName(), gameTime);
        }

        this.syncTracker.tickSync();
        this.sensors.senseWorld();

        this.brain.tick();
        DecisionTrace decision = this.brain.getLastDecisionTrace();
        if (decision != null && decision != lastObservedDecisionTrace) {
            observability.recordDecision(agentState, getNpcName(), decision);
            lastObservedDecisionTrace = decision;
        }

        this.tickRuntimeAction(gameTime);

        if(isPhase(200)){
            this.memory.tick(gameTime);
        }
    }
    public boolean isPhase(int interval) {
        // Используем ID сущности как оффсет, чтобы Григории тикали в разные моменты
        return BrainController.isPhase (this, interval);
    }

    private boolean updateNeeds() {
        // Stagger need evolution; publish only when this agent actually advances.
        if ((this.tickCount + this.getId()) % NEEDS_UPDATE_PER_TICK != 0) return false;

        agentState.advanceNeeds(NEEDS_UPDATE_PER_TICK * DOMAIN_TIME_UNITS_PER_MINECRAFT_TICK);

        for (NeedType type : NeedType.values()) {
            var need = agentState.getNeed(type.id());
            if (need != null && need.decaysOverTime()) {
                syncTracker.checkNeedThreshold(type, need.getValue());
            }
        }
        return true;
    }
}
