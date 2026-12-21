package foreverlive.modid;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import foreverlive.modid.S2C.BulkNpcStatePayload;
import foreverlive.modid.S2C.NpcSyncManager;
import foreverlive.modid.S2C.ObservabilityPayload;
import foreverlive.modid.S2C.ObservabilityRequestPayload;
import foreverlive.modid.S2C.ObservabilitySyncManager;
import foreverlive.modid.S2C.WorkMarketPayload;
import foreverlive.modid.S2C.WorkMarketAssignPayload;
import foreverlive.modid.S2C.WorkProjectCreatePayload;
import foreverlive.modid.npc.SyncCategory;
import foreverlive.modid.config.ModConfig;
import foreverlive.modid.llm.*;
import foreverlive.modid.S2C.NpcDialogueRequestPayload;
import foreverlive.modid.S2C.NpcDialogueResponsePayload;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.components.memory.MemoryTag;
import net.fabricmc.api.ModInitializer;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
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
    private static final Path PROVIDER_CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("foreverlive/providers.json");
    public static LlmGateway LLM_GATEWAY;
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
		PayloadTypeRegistry.serverboundPlay().register(WorkProjectCreatePayload.ID, WorkProjectCreatePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(NpcDialogueRequestPayload.ID, NpcDialogueRequestPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(NpcDialogueResponsePayload.ID, NpcDialogueResponsePayload.CODEC);
        loadLlmConfig();
		ServerPlayNetworking.registerGlobalReceiver(NpcDialogueRequestPayload.ID, (payload, context) ->
                context.server().execute(() -> handleNpcDialogue(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ObservabilityRequestPayload.ID,
				(payload, context) -> context.server().execute(() -> {
					if (!isDeveloper(context.player())) return;
					ObservabilitySyncManager.request(context.player(), payload);
				}));
		ServerPlayNetworking.registerGlobalReceiver(WorkProjectCreatePayload.ID, (payload, context) ->
                context.server().execute(() -> {
                    if (!isDeveloper(context.player())) return;
                    createProjectFromBoard(context.player(), payload);
                }));
        ServerPlayNetworking.registerGlobalReceiver(WorkMarketAssignPayload.ID, (payload, context) ->
				context.server().execute(() -> {
                    if (!isDeveloper(context.player())) return;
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
				registerWorkCommands(dispatcher));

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

	private static void createProjectFromBoard(net.minecraft.server.level.ServerPlayer player,
                                                   WorkProjectCreatePayload payload) {
        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        try {
            var founderId = foreverlive.modid.domain.shared.ActorId.parse(payload.founderId());
            foreverlive.modid.entities.NpcEntity founder = null;
            for (var entity : level.getAllEntities()) {
                if (entity instanceof foreverlive.modid.entities.NpcEntity candidate
                        && candidate.isAlive() && candidate.actorId().equals(founderId)) {
                    founder = candidate;
                    break;
                }
            }
            if (founder == null) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Project not created: selected founder is not loaded."));
                return;
            }
            var output = new foreverlive.modid.domain.economy.resource.ResourceId(
                    payload.template() == 0 ? "minecraft:oak_log" : "minecraft:sweet_berries");
            var task = payload.template() == 0
                    ? foreverlive.modid.domain.action.ActionType.WOODCUT
                    : foreverlive.modid.domain.action.ActionType.GATHER_BERRIES;
            String title = payload.template() == 0 ? "Community wood reserve" : "Community food reserve";
            String description = payload.template() == 0
                    ? "Collect oak logs as a shared material reserve for future construction."
                    : "Gather sweet berries as a shared food reserve for the community.";
            long now = level.getGameTime();
            var project = new foreverlive.modid.domain.economy.work.WorkProject(
                    foreverlive.modid.domain.economy.work.WorkProjectId.random(), founderId,
                    title, description,
                    foreverlive.modid.domain.economy.resource.ResourceBundle.of(
                            java.util.Map.of(output, payload.amount())), now);
            var projects = foreverlive.modid.npc.economy.WorkProjectSavedData.get(level);
            projects.board().post(project);
            projects.markChanged();

            var market = foreverlive.modid.npc.economy.WorkMarketSavedData.get(level);
            var reward = foreverlive.modid.domain.economy.resource.ResourceBundle.of(
                    java.util.Map.of(new foreverlive.modid.domain.economy.resource.ResourceId(payload.rewardId()),
                            payload.rewardAmount()));
            var offer = new foreverlive.modid.application.work.WorkOfferPublishingService(market.board())
                    .postProjectResourceOffer(founderId, project, founder.resourceStore(), task, output,
                            payload.amount(), reward, title + " — gather materials",
                            description + " Deliver the requested goods to the founder.", now, now + 24000L, 1);
            if (offer.isPresent()) {
                market.markChanged();
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Created project '" + title + "' and published a funded work offer."));
            } else {
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Created project '" + title + "', but no offer was published: founder needs "
                                + payload.rewardAmount() + " " + payload.rewardId()
                                + " in inventory to fund one worker. The project remains open."));
            }
        } catch (RuntimeException exception) {
            LOGGER.warn("Rejected Job Board project creation request from {}", player.getName().getString(), exception);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Project not created: " + exception.getMessage()));
        }
    }

	private static boolean isDeveloper(net.minecraft.server.level.ServerPlayer player) {
        return player.level() instanceof net.minecraft.server.level.ServerLevel level
                && level.getServer().getPlayerList().isOp(player.nameAndId());
    }

	private static void registerWorkCommands(
			com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher) {
		var title = Commands.argument("title", StringArgumentType.greedyString())
				.executes(Foreverlive::createNpcOffer);
		var duration = Commands.argument("durationTicks",
				LongArgumentType.longArg(20, 72000)).then(title);
		var rewardUnits = Commands.argument("rewardUnits",
				LongArgumentType.longArg(1, 4096)).then(duration);
		var reward = Commands.argument("reward", StringArgumentType.word()).then(rewardUnits);
		var units = Commands.argument("units",
				LongArgumentType.longArg(1, 4096)).then(reward);
		var output = Commands.argument("output", StringArgumentType.word()).then(units);
		var task = Commands.argument("task", StringArgumentType.word()).then(output);
		var issuer = Commands.argument("issuer", StringArgumentType.word()).then(task);
		dispatcher.register(Commands.literal("flwork")
                .requires(source -> source.getEntity() == null
                        || (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player
                        && source.getServer().getPlayerList().isOp(player.nameAndId())))
				.then(Commands.literal("offer").then(issuer))
				.then(Commands.literal("project").then(Commands.argument("founder", StringArgumentType.word())
						.then(Commands.argument("resource", StringArgumentType.word())
								.then(Commands.argument("amount", LongArgumentType.longArg(1, 4096))
									.then(Commands.argument("title", StringArgumentType.greedyString())
										.executes(Foreverlive::createDeveloperProject)))))));
	}

	private static int createDeveloperProject(
			com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> context) {
		var level = context.getSource().getLevel();
		var founderId = foreverlive.modid.domain.shared.ActorId.parse(StringArgumentType.getString(context, "founder"));
		var resourceId = new foreverlive.modid.domain.economy.resource.ResourceId(
				StringArgumentType.getString(context, "resource"));
		long amount = LongArgumentType.getLong(context, "amount");
		foreverlive.modid.entities.NpcEntity founder = null;
		for (var entity : level.getAllEntities()) {
			if (entity instanceof foreverlive.modid.entities.NpcEntity candidate
					&& candidate.isAlive() && candidate.actorId().equals(founderId)) {
				founder = candidate;
				break;
			}
		}
		if (founder == null) {
			context.getSource().sendFailure(net.minecraft.network.chat.Component.literal(
					"Founder NPC is not loaded in this world"));
			return 0;
		}
		var project = new foreverlive.modid.domain.economy.work.WorkProject(
				foreverlive.modid.domain.economy.work.WorkProjectId.random(), founderId,
				StringArgumentType.getString(context, "title"),
				"Developer-authored project",
				foreverlive.modid.domain.economy.resource.ResourceBundle.of(java.util.Map.of(resourceId, amount)),
				level.getGameTime());
		var saved = foreverlive.modid.npc.economy.WorkProjectSavedData.get(level);
		saved.board().post(project);
		saved.markChanged();
		context.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
				"Created project " + project.id() + " (" + project.title() + ")"), false);
		return 1;
	}

	private static int createNpcOffer(
			com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> context)
			throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		var level = context.getSource().getLevel();
		var issuerId = foreverlive.modid.domain.shared.ActorId.parse(StringArgumentType.getString(context, "issuer"));
		String taskName = StringArgumentType.getString(context, "task");
		var outputId = new foreverlive.modid.domain.economy.resource.ResourceId(
				StringArgumentType.getString(context, "output"));
		var rewardId = new foreverlive.modid.domain.economy.resource.ResourceId(
				StringArgumentType.getString(context, "reward"));
		long units = LongArgumentType.getLong(context, "units");
		long rewardUnits = LongArgumentType.getLong(context, "rewardUnits");
		long duration = LongArgumentType.getLong(context, "durationTicks");
		var task = switch (taskName) {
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
				issuerId, task.value(), StringArgumentType.getString(context, "title"),
				"Developer-authored offer funded by the issuer NPC",
				foreverlive.modid.domain.economy.resource.ResourceBundle.empty(),
				foreverlive.modid.domain.economy.resource.ResourceBundle.of(java.util.Map.of(outputId, units)),
				rewardBundle, now, now + duration, null, 1);
		var market = foreverlive.modid.npc.economy.WorkMarketSavedData.get(level);
		market.board().post(offer, now);
		market.markChanged();
		String issuerName = issuer.getNpcName();
		context.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
				"Posted offer " + offer.id() + " from " + issuerName), false);
		return 1;
	}

}