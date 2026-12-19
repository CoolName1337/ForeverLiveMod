package foreverlive.modid.commands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import foreverlive.modid.ModEntities;
import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.settlement.Settlement;
import foreverlive.modid.settlement.SettlementSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.EntitySpawnReason;

public final class ForeverLiveCommands {
    private static final int DEFAULT_SETTLEMENT_RADIUS = 32;
    private static final int MAX_NPC_SPAWN_COUNT = 32;

    private ForeverLiveCommands() {
    }

    public static void register(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher) {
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

        for (int i = 0; i < count; i++) {
            int ring = i == 0 ? 0 : (int) Math.ceil(Math.sqrt(i));
            int xOffset = i == 0 ? 0 : ((i % 2 == 0) ? ring : -ring);
            int zOffset = i == 0 ? 0 : ((i % 2 == 0) ? -ring : ring);
            if (ModEntities.NPC.spawn(level, origin.offset(xOffset, 0, zOffset),
                    EntitySpawnReason.COMMAND) != null) {
                spawned++;
            }
        }

        int result = spawned;
        source.sendSuccess(() -> Component.literal("Spawned " + result + " / " + count + " NPC(s)."), true);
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
