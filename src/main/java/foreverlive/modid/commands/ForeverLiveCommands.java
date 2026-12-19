package foreverlive.modid.commands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import foreverlive.modid.ModEntities;
import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.settlement.Settlement;
import foreverlive.modid.domain.settlement.SettlementMembershipService;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.settlement.SettlementSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.EntitySpawnReason;

import java.util.UUID;
import java.util.ArrayList;
import java.util.List;

public final class ForeverLiveCommands {
    private static final int DEFAULT_SETTLEMENT_RADIUS = 32;
    private static final int MAX_NPC_SPAWN_COUNT = 32;

    private ForeverLiveCommands() {
    }

    public static void register(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher) {
        HouseholdCommands.register(dispatcher);
        NpcInspectionCommands.register(dispatcher);
        dispatcher.register(Commands.literal("fl")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
                .then(Commands.literal("npc")
                        .then(Commands.literal("spawn")
                                .executes(context -> spawnNpcs(context, 1))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_NPC_SPAWN_COUNT))
                                        .executes(context -> spawnNpcs(context,
                                                IntegerArgumentType.getInteger(context, "count"))))))
                .then(Commands.literal("settlement")
                        .then(Commands.literal("create")
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(context -> createSettlement(context,
                                                StringArgumentType.getString(context, "name")))))
                        .then(Commands.literal("populate")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_NPC_SPAWN_COUNT))
                                                .executes(context -> populateSettlement(context,
                                                        StringArgumentType.getString(context, "name"),
                                                        IntegerArgumentType.getInteger(context, "count"))))))
                        .then(Commands.literal("join")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .then(Commands.argument("npcUuid", StringArgumentType.word())
                                                .executes(context -> changeMembership(context, true)))))
                        .then(Commands.literal("leave")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .then(Commands.argument("npcUuid", StringArgumentType.word())
                                                .executes(context -> changeMembership(context, false)))))
                        .then(Commands.literal("list").executes(ForeverLiveCommands::listSettlements))
                        .then(Commands.literal("inspect")
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(context -> inspectSettlement(context,
                                                StringArgumentType.getString(context, "name")))))));
    }

    private static int spawnNpcs(CommandContext<CommandSourceStack> context, int count) {
        CommandSourceStack source = context.getSource();
        ServerLevel level = source.getLevel();
        BlockPos origin = BlockPos.containing(source.getPosition().x, source.getPosition().y,
                source.getPosition().z);
        int spawned = 0;
        List<String> spawnedIds = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            int xOffset = i == 0 ? 0 : ((i - 1) % 5) - 2;
            int zOffset = i == 0 ? 0 : ((i - 1) / 5) - 3;
            NpcEntity npc = ModEntities.NPC.spawn(level, origin.offset(xOffset, 0, zOffset),
                    EntitySpawnReason.COMMAND);
            if (npc != null) {
                spawned++;
                spawnedIds.add(npc.getUUID().toString());
            }
        }

        int result = spawned;
        source.sendSuccess(() -> Component.literal("Spawned " + result + " / " + count
                + " NPC(s). Entity UUIDs: " + String.join(", ", spawnedIds)), true);
        return spawned;
    }


    /**
     * Creates a small, immediately observable settlement population. This only establishes
     * residence; it deliberately does not assign jobs or override individual goals.
     */
    private static int populateSettlement(CommandContext<CommandSourceStack> context, String name, int count) {
        CommandSourceStack source = context.getSource();
        var repository = SettlementSavedData.get(source.getServer());
        var settlement = repository.findByName(name);
        if (settlement.isEmpty()) {
            source.sendFailure(Component.literal("Settlement not found: " + name));
            return 0;
        }
        var value = settlement.get();
        ServerLevel level = source.getLevel();
        if (!level.dimension().identifier().toString().equals(value.center().dimension())) {
            source.sendFailure(Component.literal("Travel to the settlement's dimension before populating it."));
            return 0;
        }

        SettlementMembershipService membership = new SettlementMembershipService(repository);
        int spawned = 0;
        List<String> ids = new ArrayList<>();
        BlockPos center = new BlockPos(value.center().x(), value.center().y(), value.center().z());
        for (int i = 0; i < count; i++) {
            int xOffset = ((i % 6) - 2) * 2;
            int zOffset = ((i / 6) - 2) * 2;
            NpcEntity npc = ModEntities.NPC.spawn(level, center.offset(xOffset, 0, zOffset),
                    EntitySpawnReason.COMMAND);
            if (npc == null) continue;
            if (!membership.join(value.id(), npc.actorId())) {
                npc.discard();
                continue;
            }
            spawned++;
            ids.add(npc.getUUID().toString());
        }

        int result = spawned;
        source.sendSuccess(() -> Component.literal("Populated " + value.name() + ": "
                + result + " / " + count + " resident NPC(s). They remain autonomous; no jobs were forced. "
                + "Entity UUIDs: " + String.join(", ", ids)), true);
        return spawned;
    }

    private static int createSettlement(CommandContext<CommandSourceStack> context, String rawName) {
        String name = rawName.trim();
        if (name.isEmpty() || name.length() > Settlement.MAX_NAME_LENGTH) {
            context.getSource().sendFailure(Component.literal("Settlement name must contain 1 to "
                    + Settlement.MAX_NAME_LENGTH + " characters."));
            return 0;
        }

        CommandSourceStack source = context.getSource();
        ServerLevel level = source.getLevel();
        BlockPos position = BlockPos.containing(source.getPosition().x, source.getPosition().y,
                source.getPosition().z);
        WorldPosition center = new WorldPosition(level.dimension().identifier().toString(),
                position.getX(), position.getY(), position.getZ());
        Settlement settlement = Settlement.create(name, center, DEFAULT_SETTLEMENT_RADIUS);

        if (!SettlementSavedData.get(source.getServer()).add(settlement)) {
            source.sendFailure(Component.literal("A settlement with that name already exists."));
            return 0;
        }

        source.sendSuccess(() -> Component.literal("Created settlement '" + settlement.name()
                + "' [" + settlement.id() + "] at " + center.dimension() + " "
                + center.x() + " " + center.y() + " " + center.z()
                + " (radius " + settlement.radiusBlocks() + ")."), true);
        return 1;
    }

    /**
     * Administrative membership operation. It changes a domain relationship only:
     * it never teleports, spawns, despawns, or assigns work to the NPC.
     * The UUID argument is the NPC's Minecraft entity UUID; ActorId remains the domain identity.
     */
    private static int changeMembership(CommandContext<CommandSourceStack> context, boolean joining) {
        CommandSourceStack source = context.getSource();
        String name = StringArgumentType.getString(context, "name");
        UUID entityUuid;
        try {
            entityUuid = UUID.fromString(StringArgumentType.getString(context, "npcUuid"));
        } catch (IllegalArgumentException exception) {
            source.sendFailure(Component.literal("Invalid NPC entity UUID."));
            return 0;
        }

        var repository = SettlementSavedData.get(source.getServer());
        var settlement = repository.findByName(name);
        if (settlement.isEmpty()) {
            source.sendFailure(Component.literal("Settlement not found: " + name));
            return 0;
        }

        var entity = source.getLevel().getEntity(entityUuid);
        if (!(entity instanceof NpcEntity npc)) {
            source.sendFailure(Component.literal(
                    "NPC not found in the current dimension. Use its Minecraft entity UUID."));
            return 0;
        }

        SettlementMembershipService membership = new SettlementMembershipService(repository);
        boolean changed = joining
                ? membership.join(settlement.get().id(), npc.actorId())
                : membership.leave(settlement.get().id(), npc.actorId());
        if (!changed) {
            source.sendFailure(Component.literal(joining
                    ? "NPC already belongs to another settlement, or membership could not be saved."
                    : "NPC is not a member of that settlement."));
            return 0;
        }

        source.sendSuccess(() -> Component.literal((joining ? "Added " : "Removed ")
                + npc.getNpcName() + " (" + npc.actorId() + ") "
                + (joining ? "to " : "from ") + settlement.get().name()
                + ". No AI order or teleport was issued."), true);
        return 1;
    }

    private static int listSettlements(CommandContext<CommandSourceStack> context) {
        var settlements = SettlementSavedData.get(context.getSource().getServer()).findAll();
        if (settlements.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal("No settlements have been created."), false);
            return 0;
        }

        context.getSource().sendSuccess(() -> Component.literal("Settlements (" + settlements.size() + "):"), false);
        settlements.stream().limit(20).forEach(settlement ->
                context.getSource().sendSuccess(() -> Component.literal(
                        "- " + settlement.name() + " [" + settlement.id() + "] — "
                                + settlement.center().dimension() + " "
                                + settlement.center().x() + " " + settlement.center().y() + " "
                                + settlement.center().z() + ", residents: " + settlement.residents().size()), false));
        if (settlements.size() > 20) {
            context.getSource().sendSuccess(() -> Component.literal("Showing first 20 entries."), false);
        }
        return settlements.size();
    }

    private static int inspectSettlement(CommandContext<CommandSourceStack> context, String name) {
        var settlement = SettlementSavedData.get(context.getSource().getServer()).findByName(name);
        if (settlement.isEmpty()) {
            context.getSource().sendFailure(Component.literal("Settlement not found: " + name));
            return 0;
        }

        var value = settlement.get();
        context.getSource().sendSuccess(() -> Component.literal(
                "Settlement: " + value.name()
                        + "\nID: " + value.id()
                        + "\nCenter: " + value.center().dimension() + " "
                        + value.center().x() + " " + value.center().y() + " " + value.center().z()
                        + "\nRadius: " + value.radiusBlocks()
                        + "\nResidents: " + value.residents().size()), false);
        return 1;
    }
}
