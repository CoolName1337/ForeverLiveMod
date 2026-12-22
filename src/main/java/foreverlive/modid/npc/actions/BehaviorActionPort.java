package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryEntry;
import foreverlive.modid.npc.components.memory.MemoryTag;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.npc.logic.NpcUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Objects;

/**
 * Executes the four existing goal actions through the shared AgentAction lifecycle.
 * This is deliberately an action adapter, not a second behavior/goal framework:
 * arbitration stays in NpcBrain and start/tick/stop stay in AgentActionDispatcher.
 */
public final class BehaviorActionPort implements AgentActionPort {
    private static final int DRINK_DURATION = 20;
    private static final long DRINK_SEARCH_LIMIT = 800L;

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private final NeedType needType;
    private final ActionType actionType;

    private AgentAction activeAction;
    private BlockPos targetPos;
    private boolean targetIsBed;
    private boolean inspectingChest;
    private boolean consumeDrinkOnFinish = true;
    private int drinkTicks;
    private int searchAttempts;
    private int retryTicks;
    private int actionTicks;
    private long startedAt;
    private float startSleepValue;
    private Vec3 waypoint;
    private Vec3 distantView;
    private Entity lookTarget;
    private LivingEntity primaryThreat;
    private boolean fleeing;
    private int rethinkTicks;

    public BehaviorActionPort(NpcEntity npc, AgentActionDispatcher dispatcher,
                              NeedType needType, ActionType actionType) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        this.needType = Objects.requireNonNull(needType, "needType");
        this.actionType = Objects.requireNonNull(actionType, "actionType");
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && actionType.equals(action.type())
                && npc.actorId().equals(action.actorId())
                && activeAction == null && npc.isAlive() && !npc.level().isClientSide();
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalArgumentException("Unsupported goal action");
        activeAction = action;
        startedAt = npc.level().getGameTime();
        resetState();
        switch (needType) {
            case THIRST -> startDrinking();
            case SLEEP -> startSleeping();
            case SAFETY -> updateTactics();
            case IDLE -> chooseIdleActivity();
            default -> throw new IllegalStateException("No direct action implementation for " + needType);
        }
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        long now = npc.level().getGameTime();
        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "NPC is no longer alive");
            return;
        }
        switch (needType) {
            case THIRST -> tickDrinking(now);
            case SLEEP -> tickSleeping(now);
            case SAFETY -> tickSafety(now);
            case IDLE -> tickIdle();
            default -> dispatcher.fail(action, now, "Unsupported goal action");
        }
    }

    private void resetState() {
        targetPos = null;
        targetIsBed = false;
        inspectingChest = false;
        consumeDrinkOnFinish = true;
        drinkTicks = 0;
        searchAttempts = 0;
        retryTicks = 0;
        actionTicks = 0;
        waypoint = null;
        distantView = null;
        lookTarget = null;
        primaryThreat = null;
        fleeing = false;
        rethinkTicks = 0;
    }

    // THIRST: consume carried water, inspect remembered storage/water, then search
    // a bounded number of nearby waypoints while ordinary sensors update memory.
    private void startDrinking() {
        if (NpcUtils.hasDrinkInInventory(npc)) {
            drinkTicks = DRINK_DURATION;
            return;
        }
        var known = npc.memory.getBest(MemoryCategory.BLOCKS, npc.blockPosition(), MemoryTag.WATER);
        if (known.isPresent()) {
            targetPos = known.get().getPosition();
            inspectingChest = known.get().hasTag(MemoryTag.CHEST);
        } else {
            findUnknownWaterChest();
        }
        if (targetPos != null) navigateTo(targetPos, 1.1);
        else beginWaterSearch();
    }

    private void findUnknownWaterChest() {
        var chest = npc.memory.getAllByCategory(MemoryCategory.BLOCKS).stream()
                .filter(entry -> entry.hasTag(MemoryTag.CHEST) && !entry.hasTag(MemoryTag.EMPTY_WATER))
                .min(Comparator.comparingDouble(entry -> entry.getPosition().distSqr(npc.blockPosition())));
        if (chest.isPresent()) {
            targetPos = chest.get().getPosition();
            inspectingChest = true;
        }
    }

    private void beginWaterSearch() {
        if (searchAttempts >= 4) return;
        Vec3 candidate = DefaultRandomPos.getPos(npc, 15, 7);
        if (candidate == null) {
            searchAttempts = 4;
            return;
        }
        waypoint = candidate;
        searchAttempts++;
        npc.getNavigation().moveTo(candidate.x, candidate.y, candidate.z, 1.0);
    }

    private void tickDrinking(long now) {
        if (now - startedAt >= DRINK_SEARCH_LIMIT) {
            dispatcher.fail(activeAction, now, "Drink search exceeded its bounded time budget");
            return;
        }
        if (drinkTicks > 0) {
            npc.getNavigation().stop();
            if (--drinkTicks % 10 == 0) npc.playSound(SoundEvents.GENERIC_DRINK.value(), .5f, 1f);
            if (drinkTicks == 0) {
                if (consumeDrinkOnFinish) NpcUtils.consumeDrinkFromInventory(npc);
                npc.setNeedValue(NeedType.THIRST, 100f);
                dispatcher.complete(activeAction, now, "Drank and satisfied thirst");
                clearActionState();
            }
            return;
        }

        // Memory is refreshed by NpcSensors; reconsider newly discovered sources while walking.
        if (targetPos == null) {
            var water = npc.memory.getBest(MemoryCategory.BLOCKS, npc.blockPosition(), MemoryTag.WATER);
            if (water.isPresent()) {
                targetPos = water.get().getPosition();
                inspectingChest = water.get().hasTag(MemoryTag.CHEST);
                waypoint = null;
                navigateTo(targetPos, 1.1);
            } else {
                findUnknownWaterChest();
                if (targetPos != null) {
                    waypoint = null;
                    navigateTo(targetPos, 1.1);
                } else if (waypoint != null && npc.getNavigation().isDone()) {
                    waypoint = null;
                    beginWaterSearch();
                }
            }
        }

        if (targetPos != null && npc.blockPosition().closerThan(targetPos, 2.0)) {
            npc.getNavigation().stop();
            if (inspectingChest) {
                if (NpcUtils.tryDrinkFromStorage(npc, targetPos)) {
                    npc.memory.rememberBlock(MemoryCategory.BLOCKS, targetPos, MemoryTag.CHEST, MemoryTag.WATER);
                    targetPos = null;
                    inspectingChest = false;
                    if (npc.getNeedValue(NeedType.THIRST) < 100f) startDrinking();
                } else {
                    npc.memory.rememberBlock(MemoryCategory.BLOCKS, targetPos, MemoryTag.CHEST, MemoryTag.EMPTY_WATER);
                    targetPos = null;
                    inspectingChest = false;
                    findUnknownWaterChest();
                    if (targetPos != null) navigateTo(targetPos, 1.1);
                    else beginWaterSearch();
                }
            } else {
                consumeDrinkOnFinish = false;
                drinkTicks = DRINK_DURATION;
            }
        }

        if (targetPos == null && drinkTicks == 0 && searchAttempts >= 4
                && (waypoint == null || npc.getNavigation().isDone())) {
            dispatcher.fail(activeAction, now, "No drink source was discovered in the bounded search");
            clearActionState();
        }
    }

    // SLEEP: prefer a remembered bed; otherwise use the existing quiet outdoor-spot logic.
    private void startSleeping() {
        startSleepValue = npc.getNeedValue(NeedType.SLEEP);
        targetPos = npc.memory.getBest(MemoryCategory.REST, MemoryTag.BED)
                .map(MemoryEntry::getPosition).orElse(null);
        targetIsBed = targetPos != null;
        if (targetPos == null) {
            targetPos = findOutdoorRestSpot();
            retryTicks = 100;
        }
        if (targetPos != null) navigateTo(targetPos, startSleepValue < 20 ? .8 : .6);
    }

    private BlockPos findOutdoorRestSpot() {
        BlockPos candidate = NpcUtils.findQuietSpot(npc);
        return candidate != null && NpcUtils.validateSleepingSpot(npc, candidate) ? candidate : null;
    }

    private void tickSleeping(long now) {
        if (npc.getNeedValue(NeedType.SLEEP) >= 95f) {
            dispatcher.complete(activeAction, now, "Sleep need satisfied");
            clearActionState();
            return;
        }
        if (npc.getPose() == Pose.SLEEPING) {
            if (npc.tickCount % 20 == 0) {
                npc.setNeedValue(NeedType.SLEEP, Math.min(100f, npc.getNeedValue(NeedType.SLEEP) + 2f));
                if (npc.level() instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.NOTE, npc.getX(), npc.getEyeY() + .3,
                            npc.getZ(), 1, .2, .2, .2, 0);
                }
            }
            return;
        }
        if (targetPos == null) {
            if (--retryTicks <= 0) {
                targetPos = findOutdoorRestSpot();
                retryTicks = 100;
                if (targetPos != null) navigateTo(targetPos, .8);
            }
            return;
        }
        double distance = npc.blockPosition().distSqr(targetPos);
        if (npc.getNavigation().isDone() && distance >= 2) {
            targetPos = targetIsBed ? null : findOutdoorRestSpot();
            targetIsBed = false;
            retryTicks = 100;
            if (targetPos != null) navigateTo(targetPos, .8);
            return;
        }
        if (distance < 2) {
            if (!targetIsBed && !NpcUtils.validateSleepingSpot(npc, targetPos)) {
                targetPos = findOutdoorRestSpot();
                retryTicks = 100;
                if (targetPos != null) navigateTo(targetPos, .8);
                return;
            }
            npc.getNavigation().stop();
            npc.setDeltaMovement(Vec3.ZERO);
            npc.setPos(targetPos.getX() + .5, targetPos.getY() + .2, targetPos.getZ() + .5);
            npc.setPose(Pose.SLEEPING);
        }
    }

    // SAFETY: assess the group against nearby monsters, then flee or fight.
    private void updateTactics() {
        primaryThreat = npc.memory.nearestEntities.stream()
                .filter(entity -> entity instanceof Monster && entity.isAlive())
                .map(entity -> (LivingEntity) entity)
                .min(Comparator.comparingDouble(npc::distanceToSqr)).orElse(null);
        if (primaryThreat == null) return;
        float enemyPower = 0f;
        for (Entity entity : npc.memory.nearestEntities) {
            if (entity instanceof Monster monster && monster.isAlive()) enemyPower += NpcUtils.calculatePower(monster);
        }
        float allyPower = NpcUtils.calculatePower(npc);
        for (Entity entity : npc.memory.nearestEntities) {
            if (entity instanceof NpcEntity ally && ally != npc && ally.isAlive()
                    && npc.distanceToSqr(ally) < 100) allyPower += NpcUtils.calculatePower(ally) * .8f;
        }
        fleeing = enemyPower > allyPower * 1.2f || npc.getHealth() < 8f;
        if (fleeing) {
            Vec3 away = DefaultRandomPos.getPosAway(npc, 20, 10, primaryThreat.position());
            if (away != null) npc.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
        } else {
            npc.getNavigation().moveTo(primaryThreat, 1.2);
        }
    }

    private void tickSafety(long now) {
        if (++rethinkTicks % 20 == 0) updateTactics();
        if (primaryThreat == null || !primaryThreat.isAlive()) {
            dispatcher.complete(activeAction, now, "No active hostile threat remains");
            clearActionState();
            return;
        }
        npc.getLookControl().setLookAt(primaryThreat, 30f, 30f);
        if (!fleeing) {
            double distance = npc.distanceToSqr(primaryThreat);
            if (distance > 4 && rethinkTicks % 5 == 0) npc.getNavigation().moveTo(primaryThreat, 1.2);
            if (distance <= 4 && npc.getAttackAnim(0) == 0) {
                npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                npc.doHurtTarget(primaryThreat);
            }
        }
        boolean anyHostile = npc.memory.nearestEntities.stream()
                .anyMatch(entity -> entity instanceof Monster && entity.isAlive());
        if (!anyHostile) {
            dispatcher.complete(activeAction, now, "Nearby hostile entities are no longer a threat");
            clearActionState();
        }
    }

    // IDLE is still an action. It runs the existing lightweight ambient routine without
    // adding a second task scheduler or taking goal arbitration away from NpcBrain.
    private enum IdleState { WANDER, LOOK_AROUND, VISIT_INTEREST, WATCH_SKY }
    private IdleState idleState;

    private void chooseIdleActivity() {
        long time = npc.level().getGameTime() % 24000L;
        boolean goldenHour = (time > 11500 && time < 12500) || (time > 23000 || time < 500);
        double roll = npc.getRandom().nextDouble();
        actionTicks = 100 + npc.getRandom().nextInt(200);
        if (goldenHour && roll < .7) {
            Direction direction = time > 12000 ? Direction.WEST : Direction.EAST;
            BlockPos viewPos = npc.blockPosition().relative(direction, 2);
            if (npc.level().getBlockState(viewPos).isAir()) {
                idleState = IdleState.WATCH_SKY;
                npc.getNavigation().stop();
                distantView = horizonPoint(time > 12000 ? 90f : -90f);
                return;
            }
        }
        if (roll < .1) {
            var interest = npc.memory.getBest(MemoryCategory.BLOCKS, npc.blockPosition());
            if (interest.isPresent()) {
                idleState = IdleState.VISIT_INTEREST;
                navigateTo(interest.get().getPosition(), .7);
                return;
            }
        }
        if (roll < .5) {
            Vec3 target = DefaultRandomPos.getPos(npc, 10, 3);
            if (target != null) {
                idleState = IdleState.WANDER;
                npc.getNavigation().moveTo(target.x, target.y, target.z, .7);
                return;
            }
        }
        idleState = IdleState.LOOK_AROUND;
        npc.getNavigation().stop();
    }

    private void tickIdle() {
        actionTicks--;
        if (actionTicks % 20 == 0 && idleState != IdleState.WATCH_SKY) updateLookTarget();
        if (lookTarget != null && lookTarget.isAlive()) {
            npc.getLookControl().setLookAt(lookTarget, 10f, 10f);
        } else if (idleState == IdleState.WATCH_SKY && distantView != null) {
            if (actionTicks % 20 == 0) {
                BlockPos head = npc.blockPosition().above();
                Direction direction = npc.level().getGameTime() % 24000L > 12000L ? Direction.WEST : Direction.EAST;
                if (!npc.level().getBlockState(head.relative(direction)).isAir()) chooseIdleActivity();
            }
            if (distantView != null) npc.getLookControl().setLookAt(
                    distantView.x, npc.getEyeY() + .5, distantView.z, 5f, 5f);
        } else if (idleState == IdleState.LOOK_AROUND) {
            if (actionTicks % 60 == 0) distantView = horizonPoint(
                    npc.getYRot() + (npc.getRandom().nextFloat() - .5f) * 90f);
            if (distantView != null) npc.getLookControl().setLookAt(
                    distantView.x, npc.getEyeY(), distantView.z, 3f, 3f);
        }
        if (actionTicks <= 0 || (idleState == IdleState.WANDER && npc.getNavigation().isDone())) {
            chooseIdleActivity();
        }
    }

    private void updateLookTarget() {
        var nearby = npc.memory.nearestEntities;
        if (nearby.isEmpty()) {
            lookTarget = null;
            return;
        }
        Entity candidate = nearby.getFirst();
        lookTarget = !(candidate instanceof Monster) && npc.distanceToSqr(candidate) < 64 ? candidate : null;
    }

    private Vec3 horizonPoint(float yaw) {
        double radians = Math.toRadians(-yaw);
        return new Vec3(npc.getX() + Math.sin(radians) * 10, npc.getEyeY(), npc.getZ() + Math.cos(radians) * 10);
    }

    private void navigateTo(BlockPos pos, double speed) {
        npc.getNavigation().moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, speed);
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction != action) return;
        if (needType == NeedType.SLEEP) {
            npc.setPose(Pose.STANDING);
            if (npc.getNeedValue(NeedType.SLEEP) - startSleepValue > 20) {
                npc.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.SLOWNESS, 100, 1));
            }
        }
        if (needType == NeedType.SAFETY) npc.setLastHurtByMob(null);
        npc.getNavigation().stop();
        clearActionState();
    }

    private void clearActionState() {
        activeAction = null;
        targetPos = null;
        waypoint = null;
        distantView = null;
        lookTarget = null;
        primaryThreat = null;
    }
}
