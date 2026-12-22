package foreverlive.modid.npc.behavior;

import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.memory.MemoryCategory;
import foreverlive.modid.npc.components.memory.MemoryEntry;
import foreverlive.modid.npc.components.memory.MemoryTag;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.npc.logic.NpcUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

/**
 * Per-NPC behavior planner. Behaviors are stateful tasks created per agent and ticked
 * by NpcBrain; they are not shared global registry entries.
 */
public final class NpcBehaviorEngine {
    public interface BehaviorTask {
        void onStart(NpcEntity npc);
        void onUpdate(NpcEntity npc);
        void onStop(NpcEntity npc);
        boolean isFinished(NpcEntity npc);
    }

    private final NpcEntity npc;
    public NpcBehaviorEngine(NpcEntity npc) { this.npc = npc; }

    public BehaviorTask create(NeedType goal) {
        return switch (goal) {
            case THIRST -> new ThirstTask();
            case SLEEP -> new SleepTask();
            case SAFETY -> new SafetyTask();
            case HUNGER -> new CompletedTask();
            case IDLE, SOCIAL, EXPLORE, POOP -> new IdleTask();
        };
    }

    private abstract class Task implements BehaviorTask {
        @Override public void onStop(NpcEntity ignored) { npc.getNavigation().stop(); }
        @Override public boolean isFinished(NpcEntity ignored) { return false; }
    }

    private final class CompletedTask extends Task {
        @Override public void onStart(NpcEntity ignored) { }
        @Override public void onUpdate(NpcEntity ignored) { }
        @Override public boolean isFinished(NpcEntity ignored) { return true; }
    }

    private final class IdleTask extends Task {
        private int timer;
        private Vec3 lookPoint;
        @Override public void onStart(NpcEntity ignored) { chooseActivity(); }
        private void chooseActivity() {
            timer = 80 + npc.getRandom().nextInt(140);
            if (npc.getRandom().nextFloat() < .48f) {
                Vec3 target = DefaultRandomPos.getPos(npc, 10, 4);
                if (target != null) npc.getNavigation().moveTo(target.x, target.y, target.z, .72);
            } else {
                npc.getNavigation().stop();
                float yaw = npc.getYRot() + (npc.getRandom().nextFloat() - .5f) * 100f;
                double radians = Math.toRadians(-yaw);
                lookPoint = new Vec3(npc.getX() + Math.sin(radians) * 8, npc.getEyeY(), npc.getZ() + Math.cos(radians) * 8);
            }
        }
        @Override public void onUpdate(NpcEntity ignored) {
            if (lookPoint != null) npc.getLookControl().setLookAt(lookPoint.x, lookPoint.y, lookPoint.z, 3f, 3f);
            if (--timer <= 0 || (npc.getNavigation().isDone() && timer < 65)) {
                lookPoint = null;
                chooseActivity();
            }
            if (npc.tickCount % 30 == 0 && !npc.memory.nearestEntities.isEmpty()) {
                Entity nearby = npc.memory.nearestEntities.getFirst();
                if (nearby.isAlive() && !(nearby instanceof Monster) && npc.distanceToSqr(nearby) < 64) {
                    npc.getLookControl().setLookAt(nearby, 8f, 8f);
                }
            }
        }
        @Override public void onStop(NpcEntity ignored) { super.onStop(ignored); lookPoint = null; }
    }

    private final class SleepTask extends Task {
        private BlockPos spot;
        private boolean bed;
        private int retry;
        private float startNeed;
        @Override public void onStart(NpcEntity ignored) {
            startNeed = npc.getNeedValue(NeedType.SLEEP);
            spot = npc.memory.getBest(MemoryCategory.REST, MemoryTag.BED).map(MemoryEntry::getPosition).orElse(null);
            bed = spot != null;
            if (spot == null) spot = findRestSpot();
            if (spot != null) npc.getNavigation().moveTo(spot.getX() + .5, spot.getY(), spot.getZ() + .5, .75);
            else retry = 80;
        }
        private BlockPos findRestSpot() {
            BlockPos candidate = NpcUtils.findQuietSpot(npc);
            return candidate != null && NpcUtils.validateSleepingSpot(npc, candidate) ? candidate : null;
        }
        @Override public void onUpdate(NpcEntity ignored) {
            if (npc.getPose() == Pose.SLEEPING) {
                if (npc.tickCount % 20 == 0) {
                    npc.setNeedValue(NeedType.SLEEP, Math.min(100f, npc.getNeedValue(NeedType.SLEEP) + 2f));
                    if (npc.level() instanceof ServerLevel server) server.sendParticles(ParticleTypes.NOTE,
                            npc.getX(), npc.getEyeY() + .3, npc.getZ(), 1, .2, .2, .2, 0);
                }
                return;
            }
            if (spot == null) {
                if (--retry <= 0) { spot = findRestSpot(); retry = 80; if (spot != null) npc.getNavigation().moveTo(spot.getX()+.5, spot.getY(), spot.getZ()+.5, .75); }
                return;
            }
            if (npc.getNavigation().isDone() && npc.blockPosition().distSqr(spot) > 3) {
                spot = bed ? null : findRestSpot(); bed = false; retry = 80;
                if (spot != null) npc.getNavigation().moveTo(spot.getX()+.5, spot.getY(), spot.getZ()+.5, .75);
                return;
            }
            if (npc.blockPosition().distSqr(spot) <= 3 && (!bed && !NpcUtils.validateSleepingSpot(npc, spot))) {
                spot = findRestSpot();
                if (spot != null) npc.getNavigation().moveTo(spot.getX()+.5, spot.getY(), spot.getZ()+.5, .75);
                return;
            }
            if (npc.blockPosition().distSqr(spot) <= 3) {
                npc.getNavigation().stop();
                npc.setDeltaMovement(Vec3.ZERO);
                npc.setPos(spot.getX()+.5, spot.getY()+.2, spot.getZ()+.5);
                npc.setPose(Pose.SLEEPING);
            }
        }
        @Override public void onStop(NpcEntity ignored) {
            npc.setPose(Pose.STANDING);
            if (npc.getNeedValue(NeedType.SLEEP) - startNeed > 20) npc.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.SLOWNESS, 100, 1));
            spot = null;
            super.onStop(ignored);
        }
        @Override public boolean isFinished(NpcEntity ignored) { return npc.getNeedValue(NeedType.SLEEP) >= 95f; }
    }

    private final class ThirstTask extends Task {
        private BlockPos source;
        private int drinkTicks;
        private boolean consumeInventory;
        @Override public void onStart(NpcEntity ignored) {
            if (NpcUtils.hasDrinkInInventory(npc)) { drinkTicks = 20; consumeInventory = true; return; }
            source = npc.memory.getBest(MemoryCategory.BLOCKS, npc.blockPosition(), MemoryTag.WATER)
                    .map(MemoryEntry::getPosition).orElse(null);
            if (source == null) {
                Vec3 wander = DefaultRandomPos.getPos(npc, 12, 5);
                if (wander != null) npc.getNavigation().moveTo(wander.x, wander.y, wander.z, .85);
            } else npc.getNavigation().moveTo(source.getX()+.5, source.getY(), source.getZ()+.5, .9);
        }
        @Override public void onUpdate(NpcEntity ignored) {
            if (drinkTicks > 0) {
                npc.getNavigation().stop();
                if (--drinkTicks % 10 == 0) npc.playSound(net.minecraft.sounds.SoundEvents.GENERIC_DRINK.value(), .5f, 1f);
                if (drinkTicks == 0) {
                    if (consumeInventory) NpcUtils.consumeDrinkFromInventory(npc);
                    npc.setNeedValue(NeedType.THIRST, 100f);
                }
                return;
            }
            if (source != null && npc.blockPosition().distSqr(source) <= 4) {
                if (npc.memory.getBest(MemoryCategory.BLOCKS, source, MemoryTag.CHEST).isPresent()) {
                    if (NpcUtils.tryDrinkFromStorage(npc, source)) {
                        npc.memory.rememberBlock(MemoryCategory.BLOCKS, source, MemoryTag.CHEST, MemoryTag.WATER);
                        drinkTicks = 20; consumeInventory = false;
                    } else {
                        npc.memory.rememberBlock(MemoryCategory.BLOCKS, source, MemoryTag.CHEST, MemoryTag.EMPTY_WATER);
                        source = null;
                    }
                } else if (npc.level().getFluidState(source).isSource()) {
                    drinkTicks = 20; consumeInventory = false;
                } else source = null;
            }
            if (source == null && npc.getNavigation().isDone()) {
                Vec3 wander = DefaultRandomPos.getPos(npc, 10, 4);
                if (wander != null) npc.getNavigation().moveTo(wander.x, wander.y, wander.z, .8);
            }
        }
        @Override public boolean isFinished(NpcEntity ignored) { return npc.getNeedValue(NeedType.THIRST) >= 99f; }
    }

    private final class SafetyTask extends Task {
        private LivingEntity threat;
        private boolean fleeing;
        private int reconsider;
        @Override public void onStart(NpcEntity ignored) { updateTactics(); }
        private void updateTactics() {
            threat = npc.memory.nearestEntities.stream().filter(e -> e instanceof Monster && e.isAlive())
                    .map(e -> (LivingEntity)e).min(Comparator.comparingDouble(npc::distanceToSqr)).orElse(null);
            if (threat == null) return;
            float hostilePower = NpcUtils.calculatePower(threat);
            float allyPower = NpcUtils.calculatePower(npc);
            for (Entity entity : npc.memory.nearestEntities) {
                if (entity instanceof NpcEntity ally && ally != npc && ally.isAlive() && npc.distanceToSqr(ally) < 100) {
                    allyPower += NpcUtils.calculatePower(ally) * .8f;
                }
            }
            fleeing = hostilePower > allyPower * 1.2f || npc.getHealth() < 8f;
            if (fleeing) {
                Vec3 away = DefaultRandomPos.getPosAway(npc, 18, 8, threat.position());
                if (away != null) npc.getNavigation().moveTo(away.x, away.y, away.z, 1.25);
            } else npc.getNavigation().moveTo(threat, 1.15);
        }
        @Override public void onUpdate(NpcEntity ignored) {
            if (++reconsider % 20 == 0) updateTactics();
            if (threat == null || !threat.isAlive()) return;
            npc.getLookControl().setLookAt(threat, 30f, 30f);
            if (!fleeing && npc.distanceToSqr(threat) <= 4 && npc.getAttackAnim(0) == 0) {
                npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                npc.doHurtTarget(threat);
            } else if (!fleeing && npc.distanceToSqr(threat) > 4 && reconsider % 5 == 0) {
                npc.getNavigation().moveTo(threat, 1.15);
            }
        }
        @Override public void onStop(NpcEntity ignored) { threat = null; npc.setLastHurtByMob(null); super.onStop(ignored); }
        @Override public boolean isFinished(NpcEntity ignored) {
            return threat == null || !threat.isAlive()
                    || npc.memory.nearestEntities.stream().noneMatch(e -> e instanceof Monster && e.isAlive());
        }
    }
}
