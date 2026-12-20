package foreverlive.modid;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import foreverlive.modid.S2C.BulkNpcStatePayload;
import foreverlive.modid.S2C.NpcSyncManager;
import foreverlive.modid.S2C.ObservabilityPayload;
import foreverlive.modid.S2C.ObservabilityRequestPayload;
import foreverlive.modid.S2C.ObservabilitySyncManager;
import foreverlive.modid.S2C.WorkMarketPayload;
import foreverlive.modid.S2C.WorkMarketAssignPayload;
import foreverlive.modid.npc.SyncCategory;
import foreverlive.modid.config.ModConfig;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.memory.MemoryTag;
import net.fabricmc.api.ModInitializer;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgumentType;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class Foreverlive implements ModInitializer {
	public static final String MOD_ID = "forever_live";
	public static ModConfig CONFIG;
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("fl_ai.json");
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public void loadConfig() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(CONFIG_PATH)) {
				CONFIG = gson.fromJson(Files.newBufferedReader(CONFIG_PATH), ModConfig.class);
			} else {
				CONFIG = ModConfig.createDefault();
				Files.write(CONFIG_PATH, gson.toJson(CONFIG).getBytes());
			}
		} catch (IOException ex) {
			CONFIG = ModConfig.createDefault();
			ex.printStackTrace();
		}
	}

	@Override
	public void onInitialize() {
		LOGGER.info("Let's get it");
		loadConfig();

		ModEntities.NPC.toString();
		MemoryTag.ENTITY.toString();

		FabricDefaultAttributeRegistry.register(ModEntities.NPC, NpcEntity.createAttributes());
		PayloadTypeRegistry.clientboundPlay().register(BulkNpcStatePayload.ID, BulkNpcStatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ObservabilityPayload.ID, ObservabilityPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WorkMarketPayload.ID, WorkMarketPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ObservabilityRequestPayload.ID, ObservabilityRequestPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(WorkMarketAssignPayload.ID, WorkMarketAssignPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ObservabilityRequestPayload.ID,
				(payload, context) -> context.server().execute(() ->
						ObservabilitySyncManager.request(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(WorkMarketAssignPayload.ID, (payload, context) ->
				context.server().execute(() -> {
					if (!(context.player().level() instanceof net.minecraft.server.level.ServerLevel level)) return;
					try {
						var workerId = foreverlive.modid.domain.shared.ActorId.parse(payload.workerId());
						for (var entity : level.getAllEntities()) {
							if (entity instanceof NpcEntity npc && npc.isAlive() && npc.actorId().equals(workerId)) {
								npc.brain.considerSpecificOffer(payload.offerId());
								break;
							}
						}
					} catch (IllegalArgumentException ignored) {
						LOGGER.warn("Ignored invalid work-market assignment request from {}",
								context.player().getName().getString());
					}
				}));

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(Commands.literal("flwork")
						.then(Commands.literal("offer")
								.then(Commands.argument("issuer", StringArgumentType.word())
										.then(Commands.argument("task", StringArgumentType.word())
												.then(Commands.argument("output", StringArgumentType.word())
														.then(Commands.argument("units", net.minecraft.commands.arguments.LongArgumentType.longArg(1, 4096))
																.then(Commands.argument("reward", StringArgumentType.word())
																		.then(Commands.argument("rewardUnits", net.minecraft.commands.arguments.LongArgumentType.longArg(1, 4096))
																				.then(Commands.argument("durationTicks", net.minecraft.commands.arguments.LongArgumentType.longArg(20, 72000))
																						.then(Commands.argument("title", StringArgumentType.greedyString())
																								.executes(context -> {
																									var level = context.getSource().getLevel();
																									var issuerId = foreverlive.modid.domain.shared.ActorId.parse(
																											StringArgumentType.getString(context, "issuer"));
																									var taskName = StringArgumentType.getString(context, "task");
																									var outputId = new foreverlive.modid.domain.economy.resource.ResourceId(
																											StringArgumentType.getString(context, "output"));
																									var rewardId = new foreverlive.modid.domain.economy.resource.ResourceId(
																											StringArgumentType.getString(context, "reward"));
																									long units = net.minecraft.commands.arguments.LongArgumentType.getLong(context, "units");
																									long rewardUnits = net.minecraft.commands.arguments.LongArgumentType.getLong(context, "rewardUnits");
																									long duration = net.minecraft.commands.arguments.LongArgumentType.getLong(context, "durationTicks");
																									foreverlive.modid.domain.action.ActionType task = switch (taskName) {
																										case "woodcut" -> foreverlive.modid.domain.action.ActionType.WOODCUT;
																										case "gather_berries" -> foreverlive.modid.domain.action.ActionType.GATHER_BERRIES;
																										default -> null;
																									};
																									if (task == null) {
																										context.getSource().sendFailure(net.minecraft.network.chat.Component.literal(
																												"Supported tasks: woodcut, gather_berries"));
																										return 0;
																									}
																									foreverlive.modid.entities.NpcEntity issuer = null;
																									for (var entity : level.getAllEntities()) {
																										if (entity instanceof foreverlive.modid.entities.NpcEntity candidate
																												&& candidate.isAlive() && candidate.actorId().equals(issuerId)) {
																											issuer = candidate;
																											break;
																										}
																									}
																									if (issuer == null) {
																										context.getSource().sendFailure(net.minecraft.network.chat.Component.literal(
																												"Issuer NPC is not loaded in this world"));
																										return 0;
																									}
																									var rewardBundle = foreverlive.modid.domain.economy.resource.ResourceBundle.of(
																											java.util.Map.of(rewardId, rewardUnits));
																									if (!issuer.resourceStore().snapshot().contains(rewardBundle)) {
																										context.getSource().sendFailure(net.minecraft.network.chat.Component.literal(
																												"Issuer inventory cannot fund this reward"));
																										return 0;
																									}
																									boolean validOutput = (task.equals(foreverlive.modid.domain.action.ActionType.WOODCUT)
																											&& (outputId.value().endsWith("_log") || outputId.value().endsWith("_stem")))
																											|| (task.equals(foreverlive.modid.domain.action.ActionType.GATHER_BERRIES)
																											&& outputId.value().equals("minecraft:sweet_berries"));
																									if (!validOutput) {
																										context.getSource().sendFailure(net.minecraft.network.chat.Component.literal(
																												"Output does not match the selected action"));
																										return 0;
																									}
																									long now = level.getGameTime();
																									var offer = new foreverlive.modid.domain.economy.work.WorkOffer(
																											foreverlive.modid.domain.economy.work.WorkOfferId.random(),
																											issuerId, task.value(),
																											StringArgumentType.getString(context, "title"),
																											"Developer-authored offer funded by the issuer NPC",
																											foreverlive.modid.domain.economy.resource.ResourceBundle.empty(),
																											foreverlive.modid.domain.economy.resource.ResourceBundle.of(
																													java.util.Map.of(outputId, units)),
																											rewardBundle, now, now + duration, null, 1);
																									var market = foreverlive.modid.npc.economy.WorkMarketSavedData.get(level);
																									market.board().post(offer, now);
																									market.markChanged();
																									context.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
																											"Posted offer " + offer.id() + " from " + issuer.getNpcName()), false);
																									return 1;
																								}))))))))));
		ServerTickEvents.END_SERVER_TICK.register(world -> {
			if (world.getTickCount() % 5 == 0) {
				NpcSyncManager.flush(world);
				ObservabilitySyncManager.flush(world);
			}
		});

		EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
			if (entity instanceof NpcEntity npc) {
				npc.syncTracker.markDirty(SyncCategory.NEEDS);
				LOGGER.info("Forcing sync for player {} started tracking NPC {}", player.getName().getString(), npc.getNpcName());
			}
		});
	}
}