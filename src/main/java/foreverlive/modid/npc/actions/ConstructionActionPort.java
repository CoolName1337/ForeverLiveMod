package foreverlive.modid.npc.actions;

import foreverlive.modid.application.action.AgentActionDispatcher;
import foreverlive.modid.application.action.AgentActionPort;
import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.action.AgentAction;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.work.WorkContract;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.economy.WorkMarketSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Contract-backed construction at the issuer's site, with rollback on interruption. */
public final class ConstructionActionPort implements AgentActionPort {
    private static final ResourceId OAK_LOG = new ResourceId("minecraft:oak_log");
    private static final ResourceId OAK_PLANKS = new ResourceId("minecraft:oak_planks");
    private static final ResourceId CAMPFIRE = new ResourceId("minecraft:campfire");
    private static final long STEP_INTERVAL = 5L;
    private static final long TRAVEL_TIMEOUT = 1_200L;

    private record Placement(BlockPos position, BlockState state) { }

    private final NpcEntity npc;
    private final AgentActionDispatcher dispatcher;
    private final ActionType actionType;
    private AgentAction activeAction;
    private NpcEntity issuer;
    private ResourceBundle consumedMaterials = ResourceBundle.empty();
    private final List<Placement> plan = new ArrayList<>();
    private final Map<BlockPos, BlockState> originals = new LinkedHashMap<>();
    private int nextPlacement;
    private long nextStepAt;
    private long startedAt;
    private int routeReplans;
    private boolean travelling;

    public ConstructionActionPort(NpcEntity npc, AgentActionDispatcher dispatcher, ActionType actionType) {
        this.npc = Objects.requireNonNull(npc, "npc");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
        this.actionType = Objects.requireNonNull(actionType, "actionType");
        if (!ActionType.BUILD_SHELTER.equals(actionType) && !ActionType.BUILD_CAMPFIRE.equals(actionType)) {
            throw new IllegalArgumentException("Unsupported construction action type");
        }
    }

    @Override
    public boolean canExecute(AgentAction action) {
        return action != null && actionType.equals(action.type()) && action.contractId() != null
                && npc.actorId().equals(action.actorId()) && npc.isAlive()
                && !npc.level().isClientSide() && activeAction == null;
    }

    @Override
    public void start(AgentAction action) {
        if (!canExecute(action)) throw new IllegalStateException("NPC cannot execute this construction contract");
        if (!(npc.level() instanceof ServerLevel level)) {
            throw new IllegalStateException("Construction is server-authoritative");
        }
        WorkContract contract = WorkMarketSavedData.get(level).board().findContract(action.contractId())
                .filter(WorkContract::isActive)
                .orElseThrow(() -> new IllegalStateException("Construction contract is missing or inactive"));
        plan.clear();
        originals.clear();
        nextPlacement = 0;
        issuer = null;
        travelling = false;
        consumedMaterials = ResourceBundle.empty();
        ResourceBundle requiredMaterials = contract.offer().requiredMaterials();
        ResourceBundle blueprintMaterials = ActionType.BUILD_SHELTER.equals(actionType)
                ? ResourceBundle.of(Map.of(OAK_LOG, 8L, OAK_PLANKS, 9L))
                : ResourceBundle.of(Map.of(CAMPFIRE, 1L));
        if (!requiredMaterials.equals(blueprintMaterials)) {
            throw new IllegalArgumentException("Construction offer materials must exactly match the selected blueprint");
        }

        issuer = findIssuer(level, contract);
        if (issuer == null) throw new IllegalStateException("Construction issuer is not loaded");
        BlockPos origin = issuer.blockPosition();
        if (ActionType.BUILD_SHELTER.equals(actionType)) createShelterPlan(origin);
        else createCampfirePlan(origin, issuer.getDirection());
        validatePlan(level);
        if (!npc.resourceStore().tryConsume(requiredMaterials)) {
            throw new IllegalStateException("Worker no longer has the construction materials");
        }

        consumedMaterials = requiredMaterials;
        activeAction = action;
        startedAt = level.getGameTime();
        nextStepAt = startedAt;
        routeReplans = 0;
        travelling = npc.distanceToSqr(issuer) > 9.0;
        if (travelling && !npc.getNavigation().moveTo(issuer, 1.0)) {
            throw new IllegalStateException("Builder could not navigate to the project owner's construction site");
        }
        action.updateExplanation(travelling
                ? "Travelling to the construction site near " + issuer.getNpcName()
                : "Construction site validated; placing " + plan.size() + " blocks");
    }

    @Override
    public void tick(AgentAction action) {
        if (activeAction != action) return;
        if (!(npc.level() instanceof ServerLevel level)) {
            dispatcher.fail(action, npc.level().getGameTime(), "Construction lost its server world");
            return;
        }
        long now = level.getGameTime();
        if (!npc.isAlive()) {
            dispatcher.fail(action, now, "Builder is no longer alive");
            return;
        }
        if (travelling) {
            if (issuer == null || !issuer.isAlive() || issuer.level() != npc.level()
                    || now - startedAt >= TRAVEL_TIMEOUT) {
                dispatcher.fail(action, now, "Builder could not reach the issuer's construction site");
                return;
            }
            if (npc.distanceToSqr(issuer) <= 9.0) {
                npc.getNavigation().stop();
                validatePlan(level);
                travelling = false;
                nextStepAt = now;
                action.updateExplanation("Reached the construction site; beginning block placement");
            } else if (npc.getNavigation().isDone()) {
                if (routeReplans++ >= 4 || !npc.getNavigation().moveTo(issuer, 1.0)) {
                    dispatcher.fail(action, now, "Builder navigation to the construction site failed");
                    return;
                }
            }
            return;
        }
        if (now < nextStepAt) return;
        nextStepAt = now + STEP_INTERVAL;

        if (nextPlacement >= plan.size()) {
            activeAction = null;
            consumedMaterials = ResourceBundle.empty();
            plan.clear();
            originals.clear();
            issuer = null;
            dispatcher.complete(action, now,
                    ActionType.BUILD_SHELTER.equals(actionType)
                            ? "Completed a small oak shelter at the issuer's site"
                            : "Placed and lit a campfire at the issuer's site");
            return;
        }

        Placement placement = plan.get(nextPlacement);
        if (!level.hasChunkAt(placement.position()) || !level.getBlockState(placement.position()).isAir()) {
            dispatcher.fail(action, now, "Construction site changed before the next block could be placed");
            return;
        }
        originals.put(placement.position(), level.getBlockState(placement.position()));
        if (!level.setBlockAndUpdate(placement.position(), placement.state())) {
            dispatcher.fail(action, now, "Minecraft rejected a planned block placement");
            return;
        }
        nextPlacement++;
        action.updateExplanation("Construction progress: " + nextPlacement + "/" + plan.size() + " blocks");
    }

    @Override
    public void stop(AgentAction action, String reason) {
        if (activeAction != action && consumedMaterials.isEmpty()) return;
        npc.getNavigation().stop();
        rollbackAndRefund();
        activeAction = null;
        issuer = null;
        travelling = false;
        routeReplans = 0;
    }

    private void createShelterPlan(BlockPos origin) {
        int[][] corners = {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};
        for (int[] corner : corners) {
            for (int y = 0; y < 2; y++) {
                plan.add(new Placement(origin.offset(corner[0], y, corner[1]), Blocks.OAK_LOG.defaultBlockState()));
            }
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                plan.add(new Placement(origin.offset(x, 2, z), Blocks.OAK_PLANKS.defaultBlockState()));
            }
        }
    }

    private void createCampfirePlan(BlockPos origin, Direction direction) {
        plan.add(new Placement(origin.relative(direction), Blocks.CAMPFIRE.defaultBlockState()));
    }

    private void validatePlan(ServerLevel level) {
        for (Placement placement : plan) {
            BlockPos position = placement.position();
            if (!level.hasChunkAt(position) || !level.getBlockState(position).isAir()) {
                throw new IllegalStateException("Construction site is obstructed at " + position);
            }
        }
        if (ActionType.BUILD_CAMPFIRE.equals(actionType)) {
            BlockPos position = plan.getFirst().position();
            if (!level.hasChunkAt(position.below()) || !level.getBlockState(position.below()).blocksMotion()) {
                throw new IllegalStateException("A campfire requires a solid supporting block");
            }
        } else {
            for (int index = 0; index < 8; index += 2) {
                BlockPos postBase = plan.get(index).position();
                if (!level.hasChunkAt(postBase.below()) || !level.getBlockState(postBase.below()).blocksMotion()) {
                    throw new IllegalStateException("Shelter support posts require solid ground");
                }
            }
        }
    }

    private NpcEntity findIssuer(ServerLevel level, WorkContract contract) {
        for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
            if (entity instanceof NpcEntity candidate && candidate.isAlive()
                    && candidate.actorId().equals(contract.issuerId())) return candidate;
        }
        return null;
    }

    private void rollbackAndRefund() {
        if (npc.level() instanceof ServerLevel level) {
            for (Map.Entry<BlockPos, BlockState> original : originals.entrySet()) {
                level.setBlockAndUpdate(original.getKey(), original.getValue());
            }
        }
        if (!consumedMaterials.isEmpty()) {
            if (!npc.resourceStore().tryStore(consumedMaterials)) {
                throw new IllegalStateException("Could not return materials after interrupted construction");
            }
        }
        consumedMaterials = ResourceBundle.empty();
        plan.clear();
        originals.clear();
        nextPlacement = 0;
    }
}