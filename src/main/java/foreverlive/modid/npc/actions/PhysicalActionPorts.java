package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.logic.NpcUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.Objects;
import java.util.UUID;

/**
 * Server-authoritative implementation of primitive physical operations.
 * Parameters are plain strings so planning/domain code never depends on Minecraft types.
 */
public final class PhysicalActionPorts {
    private PhysicalActionPorts() {}

    public static void registerAll(NpcEntity npc, AgentActionDispatcher dispatcher) {
        register(npc, dispatcher, ActionType.MOVE_TO, Operation.MOVE);
        register(npc, dispatcher, ActionType.LOOK_AT, Operation.LOOK);
        register(npc, dispatcher, ActionType.BREAK_BLOCK, Operation.BREAK);
        register(npc, dispatcher, ActionType.PLACE_BLOCK, Operation.PLACE);
        register(npc, dispatcher, ActionType.USE_ITEM, Operation.USE);
        register(npc, dispatcher, ActionType.PICKUP_ITEM, Operation.PICKUP);
        register(npc, dispatcher, ActionType.INTERACT_BLOCK, Operation.INTERACT);
        register(npc, dispatcher, ActionType.ATTACK_ENTITY, Operation.ATTACK);
        register(npc, dispatcher, ActionType.EQUIP_ITEM, Operation.EQUIP);
        register(npc, dispatcher, ActionType.OPEN_CONTAINER, Operation.CONTAINER);
    }

    private static void register(NpcEntity npc, AgentActionDispatcher dispatcher, ActionType type, Operation operation) {
        dispatcher.register(type, new Port(npc, dispatcher, type, operation));
    }

    private enum Operation { MOVE, LOOK, BREAK, PLACE, USE, PICKUP, INTERACT, ATTACK, EQUIP, CONTAINER }

    private static final class Port implements AgentActionPort {
        private static final long TIMEOUT = 240L;
        private final NpcEntity npc;
        private final AgentActionDispatcher dispatcher;
        private final ActionType type;
        private final Operation operation;
        private AgentAction active;
        private BlockPos targetPos;
        private Entity targetEntity;
        private long startedAt;

        private Port(NpcEntity npc, AgentActionDispatcher dispatcher, ActionType type, Operation operation) {
            this.npc = Objects.requireNonNull(npc);
            this.dispatcher = Objects.requireNonNull(dispatcher);
            this.type = type;
            this.operation = operation;
        }

        @Override public boolean canExecute(AgentAction action) {
            if (action == null || !type.equals(action.type()) || !npc.actorId().equals(action.actorId())
                    || active != null || !npc.isAlive() || npc.level().isClientSide()) return false;
            return switch (operation) {
                case MOVE, LOOK -> hasCoordinates(action);
                case BREAK, PLACE, INTERACT, CONTAINER -> hasCoordinates(action);
                case PICKUP, ATTACK -> findEntity(action) != null;
                case USE, EQUIP -> action.intParameter("slot", -1) >= 0
                        && action.intParameter("slot", -1) < npc.getInventory().getContainerSize();
            };
        }

        @Override public void start(AgentAction action) {
            if (!canExecute(action)) throw new IllegalStateException("Invalid parameters or unavailable physical action");
            active = action;
            startedAt = npc.level().getGameTime();
            targetPos = coordinates(action);
            targetEntity = findEntity(action);
            if (operation == Operation.MOVE) {
                boolean navigated = npc.getNavigation().moveTo(targetPos.getX() + .5, targetPos.getY(), targetPos.getZ() + .5, speed(action));
                if (!navigated) { active = null; throw new IllegalStateException("Minecraft navigation rejected the destination"); }
            } else if (operation == Operation.BREAK || operation == Operation.PLACE
                    || operation == Operation.INTERACT || operation == Operation.CONTAINER) {
                Vec3Target point = approachPoint(targetPos);
                boolean navigated = npc.getNavigation().moveTo(point.x(), point.y(), point.z(), speed(action));
                if (!navigated) { active = null; throw new IllegalStateException("Minecraft navigation rejected the interaction point"); }
            } else if (operation == Operation.PICKUP || operation == Operation.ATTACK) {
                boolean navigated = targetEntity != null && npc.getNavigation().moveTo(targetEntity, speed(action));
                if (!navigated) {
                    active = null;
                    throw new IllegalStateException("Minecraft navigation rejected the target");
                }
            }
        }

        @Override public void tick(AgentAction action) {
            if (active != action) return;
            long now = npc.level().getGameTime();
            if (!npc.isAlive()) { fail(now, "NPC died during physical action"); return; }
            if (now - startedAt > TIMEOUT) { fail(now, "Physical action timed out"); return; }

            if (operation == Operation.LOOK) {
                double dx = targetPos.getX() + .5 - npc.getX();
                double dz = targetPos.getZ() + .5 - npc.getZ();
                npc.getLookControl().setLookAt(targetPos.getX() + .5, targetPos.getY() + .5, targetPos.getZ() + .5);
                float desiredYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
                if (Math.abs(Mth.wrapDegrees(desiredYaw - npc.getYHeadRot())) <= 8.0f) {
                    complete(now, "NPC rotated toward the requested world position");
                }
                return;
            }
            if (operation == Operation.MOVE) {
                if (npc.distanceToSqr(targetPos.getX() + 0.5, targetPos.getY(), targetPos.getZ() + 0.5) <= 2.25) {
                    npc.getNavigation().stop();
                    complete(now, "NPC reached the requested position");
                } else if (npc.getNavigation().isDone()) fail(now, "Navigation ended before reaching the target");
                return;
            }
            if (operation != Operation.USE && operation != Operation.EQUIP && !arrived()) {
                if (npc.getNavigation().isDone()) fail(now, "Navigation ended before reaching the interaction range");
                return;
            }
            boolean success = switch (operation) {
                case BREAK -> breakBlock();
                case PLACE -> placeBlock(action);
                case USE -> useItem(action);
                case PICKUP -> pickupItem();
                case INTERACT -> interactBlock(action);
                case CONTAINER -> transferFromContainer(action, true);
                case ATTACK -> attackTarget();
                case EQUIP -> equip(action);
                default -> false;
            };
            if (success) complete(now, resultText());
            else fail(now, "The requested world interaction was not possible or produced no verified change");
        }

        private boolean arrived() {
            if (targetEntity != null) {
                double range = operation == Operation.PICKUP ? 2.25 : 6.25;
                return targetEntity.isAlive() && npc.distanceToSqr(targetEntity) <= range;
            }
            return targetPos != null && npc.distanceToSqr(targetPos.getX() + 0.5, targetPos.getY() + 0.5,
                    targetPos.getZ() + 0.5) <= 6.25;
        }

        private boolean breakBlock() {
            if (!(npc.level() instanceof ServerLevel level) || targetPos == null) return false;
            BlockState state = level.getBlockState(targetPos);
            if (state.isAir() || !state.getFluidState().isEmpty()) return false;
            npc.getLookControl().setLookAt(targetPos.getX() + .5, targetPos.getY() + .5, targetPos.getZ() + .5);
            npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            boolean changed = level.destroyBlock(targetPos, true, npc);
            return changed && level.getBlockState(targetPos).isAir();
        }

        private int firstBlockSlot() {
            for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
                if (npc.getInventory().getItem(i).getItem() instanceof BlockItem) return i;
            }
            return -1;
        }

        private boolean placeBlock(AgentAction action) {
            if (!(npc.level() instanceof ServerLevel level) || targetPos == null || !level.getBlockState(targetPos).canBeReplaced()) return false;
            int slot = action.intParameter("slot", firstBlockSlot());
            if (slot < 0 || slot >= npc.getInventory().getContainerSize()) return false;
            ItemStack stack = npc.getInventory().getItem(slot);
            if (!(stack.getItem() instanceof BlockItem blockItem)) return false;
            BlockState state = blockItem.getBlock().defaultBlockState();
            if (!state.canSurvive(level, targetPos) || !level.setBlock(targetPos, state, 3)) return false;
            stack.shrink(1);
            npc.getInventory().setChanged();
            npc.resourceStore().snapshot();
            return level.getBlockState(targetPos).is(state.getBlock());
        }

        private boolean useItem(AgentAction action) {
            int slot = action.intParameter("slot", -1);
            if (slot < 0 || slot >= npc.getInventory().getContainerSize()) return false;
            ItemStack stack = npc.getInventory().getItem(slot);
            if (stack.isEmpty()) return false;
            if (stack.has(DataComponents.FOOD)) {
                NpcUtils.consumeFoodStack(npc, stack);
                npc.getInventory().setChanged();
                npc.resourceStore().snapshot();
                return true;
            }
            int beforeCount = stack.getCount();
            ItemStack result = stack.finishUsingItem(npc.level(), npc);
            if (result != stack || stack.getCount() != beforeCount) {
                npc.getInventory().setItem(slot, result);
                npc.getInventory().setChanged();
                npc.resourceStore().snapshot();
                return true;
            }
            return false;
        }

        private boolean pickupItem() {
            if (!(targetEntity instanceof ItemEntity item) || !item.isAlive()) return false;
            ItemStack dropped = item.getItem();
            int before = dropped.getCount();
            ItemStack remainder = npc.getInventory().addItem(dropped);
            int moved = before - remainder.getCount();
            if (moved <= 0) return false;
            if (remainder.isEmpty()) item.discard();
            else item.setItem(remainder);
            npc.getInventory().setChanged();
            npc.resourceStore().snapshot();
            npc.playSound(SoundEvents.ITEM_PICKUP, .5f, 1.5f);
            return true;
        }

        private boolean interactBlock(AgentAction action) {
            if (targetPos == null) return false;
            if (npc.level().getBlockEntity(targetPos) instanceof Container) return transferFromContainer(action, false);
            BlockState state = npc.level().getBlockState(targetPos);
            if (state.hasProperty(BlockStateProperties.OPEN)) {
                boolean opened = !state.getValue(BlockStateProperties.OPEN);
                boolean changed = npc.level().setBlock(targetPos, state.setValue(BlockStateProperties.OPEN, opened), 3);
                if (changed) npc.level().playSound(null, targetPos, opened ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE,
                        SoundSource.BLOCKS, .7f, 1f);
                return changed;
            }
            if (state.hasProperty(BlockStateProperties.POWERED)) {
                boolean powered = !state.getValue(BlockStateProperties.POWERED);
                boolean changed = npc.level().setBlock(targetPos, state.setValue(BlockStateProperties.POWERED, powered), 3);
                if (changed) npc.level().scheduleTick(targetPos, state.getBlock(), 20);
                return changed;
            }
            return false;
        }

        private boolean transferFromContainer(AgentAction action, boolean allItems) {
            if (targetPos == null || !(npc.level().getBlockEntity(targetPos) instanceof Container container)) return false;
            boolean changed = false;
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                ItemStack source = container.getItem(slot);
                if (source.isEmpty()) continue;
                if (!allItems && action.parameter("item") != null
                        && !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(source.getItem()).toString().equals(action.parameter("item"))) continue;
                ItemStack offered = source.copy();
                ItemStack remainder = npc.getInventory().addItem(offered);
                int moved = source.getCount() - remainder.getCount();
                if (moved > 0) {
                    source.shrink(moved);
                    changed = true;
                    if (!allItems) break;
                }
            }
            if (changed) {
                container.setChanged();
                npc.getInventory().setChanged();
                npc.resourceStore().snapshot();
            }
            if (changed || allItems) {
                npc.level().playSound(null, targetPos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, .5f, 1f);
            }
            return changed || allItems;
        }

        private boolean attackTarget() {
            if (!(targetEntity instanceof LivingEntity living) || !living.isAlive()) return false;
            npc.getLookControl().setLookAt(living, 30f, 30f);
            npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            return npc.doHurtTarget(living);
        }

        private boolean equip(AgentAction action) {
            int slot = action.intParameter("slot", -1);
            ItemStack stack = npc.getInventory().getItem(slot);
            if (stack.isEmpty()) return false;
            ItemStack previous = npc.getMainHandItem();
            if (!previous.isEmpty()) {
                ItemStack remainder = npc.getInventory().addItem(previous.copy());
                if (!remainder.isEmpty()) return false;
            }
            npc.setItemSlot(EquipmentSlot.MAINHAND, stack.copy());
            stack.shrink(stack.getCount());
            npc.getInventory().setChanged();
            npc.resourceStore().snapshot();
            return true;
        }

        private String resultText() {
            return switch (operation) {
                case BREAK -> "Block was broken and world drops were generated";
                case PLACE -> "Block was placed and inventory was charged";
                case USE -> "Item use completed";
                case PICKUP -> "Dropped item was collected into the NPC inventory";
                case INTERACT -> "Container interaction transferred matching items";
                case CONTAINER -> "Container was inspected and available items were transferred";
                case ATTACK -> "Attack was applied to the target entity";
                case EQUIP -> "Inventory item was equipped in the main hand";
                default -> "Physical action completed";
            };
        }

        private void complete(long now, String reason) {
            dispatcher.complete(active, now, reason);
            clear();
        }
        private void fail(long now, String reason) {
            dispatcher.fail(active, now, reason);
            clear();
        }
        @Override public void stop(AgentAction action, String reason) {
            if (active != action) return;
            npc.getNavigation().stop();
            clear();
        }
        private void clear() { active = null; targetPos = null; targetEntity = null; }

        private Vec3Target approachPoint(BlockPos pos) {
            if (pos == null) throw new IllegalArgumentException("Target block position is required");
            BlockPos stand = pos.above();
            if (!npc.level().getBlockState(stand).isAir()) {
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    BlockPos candidate = pos.relative(direction);
                    if (npc.level().getBlockState(candidate).isAir() && npc.level().getBlockState(candidate.above()).isAir()) {
                        stand = candidate; break;
                    }
                }
            }
            return new Vec3Target(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        }
        private boolean hasCoordinates(AgentAction a) {
            return a.parameter("x") != null && a.parameter("y") != null && a.parameter("z") != null;
        }
        private BlockPos coordinates(AgentAction a) {
            return hasCoordinates(a) ? new BlockPos(a.intParameter("x", 0), a.intParameter("y", 0), a.intParameter("z", 0)) : null;
        }
        private Entity findEntity(AgentAction a) {
            UUID id = parseUuid(a.parameter("entity"));
            if (id == null) return null;
            return npc.level().getEntitiesOfClass(Entity.class, npc.getBoundingBox().inflate(64.0),
                    candidate -> candidate.getUUID().equals(id)).stream().findFirst().orElse(null);
        }
        private static UUID parseUuid(String value) {
            try { return value == null ? null : UUID.fromString(value); }
            catch (IllegalArgumentException ignored) { return null; }
        }
        private double speed(AgentAction a) { return Math.max(.1, Math.min(2.0, a.doubleParameter("speed", 1.0))); }
    }

    private record Vec3Target(double x, double y, double z) {
        private boolean moveTo(NpcEntity npc, double speed) {
            return npc.getNavigation().moveTo(x, y, z, speed);
        }
    }
}
