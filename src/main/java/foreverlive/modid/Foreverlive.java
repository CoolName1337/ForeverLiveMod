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
import foreverlive.modid.S2C.NpcVoiceRequestPayload;
import foreverlive.modid.voice.SttProvider;
import foreverlive.modid.voice.OpenAiCompatibleSttProvider;
import foreverlive.modid.voice.GeminiSttProvider;
import foreverlive.modid.voice.PcmWav;
import foreverlive.modid.voice.TtsProvider;
import foreverlive.modid.voice.OpenAiCompatibleTtsProvider;
import foreverlive.modid.voice.EdgeTtsProvider;
import foreverlive.modid.voice.GeminiTtsProvider;
import foreverlive.modid.S2C.NpcSpeechAudioPayload;
import foreverlive.modid.S2C.NpcVoiceCancelPayload;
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
    public static SttProvider STT_PROVIDER;
    public static TtsProvider TTS_PROVIDER;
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
        PayloadTypeRegistry.serverboundPlay().register(NpcVoiceRequestPayload.ID, NpcVoiceRequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(NpcVoiceCancelPayload.ID, NpcVoiceCancelPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(NpcDialogueResponsePayload.ID, NpcDialogueResponsePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(NpcSpeechAudioPayload.ID, NpcSpeechAudioPayload.CODEC);
        loadLlmConfig();
		ServerPlayNetworking.registerGlobalReceiver(NpcDialogueRequestPayload.ID, (payload, context) ->
                context.server().execute(() -> handleNpcDialogue(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(NpcVoiceRequestPayload.ID, (payload, context) ->
                context.server().execute(() -> handleNpcVoice(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(NpcVoiceCancelPayload.ID, (payload, context) ->
                context.server().execute(() -> invalidateVoiceTurn(context.player().getUUID())));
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


    private static final java.util.concurrent.ConcurrentHashMap<java.util.UUID, Long> VOICE_COOLDOWNS = new java.util.concurrent.ConcurrentHashMap<>();

    private static final java.util.concurrent.ConcurrentHashMap<java.util.UUID, java.util.concurrent.atomic.AtomicLong> VOICE_GENERATIONS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static long invalidateVoiceTurn(java.util.UUID playerId) {
        return VOICE_GENERATIONS.computeIfAbsent(playerId, ignored -> new java.util.concurrent.atomic.AtomicLong())
                .incrementAndGet();
    }

    private static boolean isCurrentVoiceTurn(java.util.UUID playerId, long generation) {
        var current = VOICE_GENERATIONS.get(playerId);
        return current != null && current.get() == generation;
    }

    private static void handleNpcVoice(net.minecraft.server.level.ServerPlayer player,
                                       NpcVoiceRequestPayload payload) {
        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        // Invalidate the previous response immediately, before asynchronous transcription.
        final long voiceGeneration = invalidateVoiceTurn(player.getUUID());
        byte[] audio = payload.wavAudio();
        try {
            PcmWav.validateAndGetDurationMillis(audio);
        } catch (IllegalArgumentException invalid) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Голосовое сообщение отклонено: неподдерживаемый формат или размер."));
            return;
        }
        long now = level.getGameTime();
        long nextAllowed = VOICE_COOLDOWNS.getOrDefault(player.getUUID(), 0L);
        if (now < nextAllowed) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Подожди перед следующим голосовым сообщением."));
            return;
        }
        var entity = level.getEntity(payload.entityId());
        if (!(entity instanceof NpcEntity npc) || !npc.isAlive()
                || player.distanceToSqr(npc) > 64.0 || !player.hasLineOfSight(npc)) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("NPC слишком далеко или не виден."));
            return;
        }
        if (STT_PROVIDER == null) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Распознавание речи не настроено. Проверь раздел stt в config/foreverlive/providers.json."));
            return;
        }
        VOICE_COOLDOWNS.put(player.getUUID(), now + 100L);
        STT_PROVIDER.transcribe(audio).whenComplete((transcript, error) ->
                level.getServer().execute(() -> {
                    if (!isCurrentVoiceTurn(player.getUUID(), voiceGeneration)
                            || player.isRemoved() || player.level() != level || !npc.isAlive()) return;
                    if (error != null || transcript == null || transcript.isBlank()) {
                        player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                                "Не удалось распознать речь. Попробуй ещё раз."));
                        LOGGER.warn("STT request failed for player {}: {}",
                                player.getName().getString(),
                                error == null ? "empty transcript" : error.getClass().getSimpleName());
                        return;
                    }
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Вы (голос): " + transcript));
                    handleNpcDialogue(player, new NpcDialogueRequestPayload(
                            payload.entityId(), transcript, payload.conversationId()));
                }));
    }

    private static final java.util.concurrent.ConcurrentHashMap<java.util.UUID, Long> DIALOGUE_COOLDOWNS = new java.util.concurrent.ConcurrentHashMap<>();

    private static void loadLlmConfig() {
        try {
            Files.createDirectories(PROVIDER_CONFIG_PATH.getParent());
            if (!Files.exists(PROVIDER_CONFIG_PATH)) {
                String example = """
                        {
                          "enabled": true,
                          "googleApiKey": "",
                          "llm": {
                            "provider": "gemini",
                            "endpoint": "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                            "model": "gemini-3.8-flash",
                            "apiKey": "",
                            "timeoutSeconds": 30,
                            "maxOutputTokens": 220
                          },
                          "stt": {
                            "provider": "gemini",
                            "model": "gemini-3.8-flash",
                            "apiKey": "",
                            "timeoutSeconds": 30
                          },
                          "tts": {
                            "provider": "gemini",
                            "model": "gemini-3.8-flash-tts",
                            "voice": "Kore",
                            "apiKey": "",
                            "timeoutSeconds": 35
                          }
                        }
                        """;
                Files.writeString(PROVIDER_CONFIG_PATH, example);
            }
            JsonObject root = JsonParser.parseString(Files.readString(PROVIDER_CONFIG_PATH)).getAsJsonObject();
            String sharedGoogleKey = jsonString(root, "googleApiKey", "");
            JsonObject llm = root.has("llm") && root.get("llm").isJsonObject()
                    ? root.getAsJsonObject("llm") : new JsonObject();
            boolean enabled = root.has("enabled") && root.get("enabled").getAsBoolean();
            String provider = jsonString(llm, "provider", "openai-compatible");
            String endpoint = jsonString(llm, "endpoint", "http://127.0.0.1:11434/v1/chat/completions");
            String model = jsonString(llm, "model", "llama3.1");
            int timeout = Math.max(2, Math.min(90, llm.has("timeoutSeconds") ? llm.get("timeoutSeconds").getAsInt() : 12));
            int output = Math.max(32, Math.min(1024, llm.has("maxOutputTokens") ? llm.get("maxOutputTokens").getAsInt() : 220));
            java.util.List<String> keys = new java.util.ArrayList<>();
            String directLlmKey = jsonString(llm, "apiKey", "");
            if (directLlmKey.isBlank()) directLlmKey = sharedGoogleKey;
            if (!directLlmKey.isBlank()) keys.add(directLlmKey);
            if (llm.has("apiKeys") && llm.get("apiKeys").isJsonArray()) {
                for (var item : llm.getAsJsonArray("apiKeys")) {
                    if (item.isJsonPrimitive()) {
                        String value = item.getAsString().trim();
                        if (!value.isBlank() && !keys.contains(value)) keys.add(value);
                    }
                }
            }
            if (llm.has("apiKeyEnvs") && llm.get("apiKeyEnvs").isJsonArray()) {
                for (var item : llm.getAsJsonArray("apiKeyEnvs")) {
                    String value = System.getenv(item.getAsString());
                    if (value != null && !value.isBlank()) keys.add(value);
                }
            } else {
                String envName = jsonString(llm, "apiKeyEnv", "");
                String value = envName.isBlank() ? null : System.getenv(envName);
                if (value != null && !value.isBlank()) keys.add(value);
            }
            var config = new LlmProviderConfig(provider, java.net.URI.create(endpoint), model, keys,
                    java.time.Duration.ofSeconds(timeout), output, enabled);
            LLM_GATEWAY = new LlmGateway(new OpenAiCompatibleProvider(config), new FallbackBank(),
                    turn -> "general");

            STT_PROVIDER = null;
            if (enabled && root.has("stt") && root.get("stt").isJsonObject()) {
                JsonObject stt = root.getAsJsonObject("stt");
                String sttProvider = jsonString(stt, "provider", "openai-compatible");
                String sttModel = jsonString(stt, "model", "whisper-1");
                String sttKey = jsonString(stt, "apiKey", "");
                if (sttKey.isBlank()) sttKey = sharedGoogleKey;
                String keyEnv = jsonString(stt, "apiKeyEnv", "");
                if (sttKey.isBlank() && !keyEnv.isBlank())
                    sttKey = java.util.Optional.ofNullable(System.getenv(keyEnv)).orElse("");
                int sttTimeout = Math.max(2, Math.min(90,
                        stt.has("timeoutSeconds") ? stt.get("timeoutSeconds").getAsInt() : 20));
                if (sttProvider.equalsIgnoreCase("gemini")) {
                    STT_PROVIDER = new GeminiSttProvider(sttKey, sttModel, java.time.Duration.ofSeconds(sttTimeout));
                    LOGGER.info("ForeverLive Gemini STT ({}) configured", sttModel);
                } else {
                    String sttEndpoint = jsonString(stt, "endpoint", "");
                    if (!sttEndpoint.isBlank() && (sttProvider.equalsIgnoreCase("openai-compatible")
                            || sttProvider.equalsIgnoreCase("openai"))) {
                        STT_PROVIDER = new OpenAiCompatibleSttProvider(java.net.URI.create(sttEndpoint),
                                sttModel, sttKey, java.time.Duration.ofSeconds(sttTimeout));
                        LOGGER.info("ForeverLive STT provider {} ({}) configured", sttProvider, sttModel);
                    } else LOGGER.warn("STT is disabled: unsupported provider or missing endpoint");
                }
            }

            TTS_PROVIDER = null;
            if (enabled && root.has("tts") && root.get("tts").isJsonObject()) {
                JsonObject tts = root.getAsJsonObject("tts");
                String ttsProvider = jsonString(tts, "provider", "openai-compatible");
                String ttsVoice = jsonString(tts, "voice", "alloy");
                int ttsTimeout = Math.max(2, Math.min(120,
                        tts.has("timeoutSeconds") ? tts.get("timeoutSeconds").getAsInt() : 35));
                String ttsModel = jsonString(tts, "model", "tts-1");
                String ttsKey = jsonString(tts, "apiKey", "");
                if (ttsKey.isBlank()) ttsKey = sharedGoogleKey;
                String keyEnv = jsonString(tts, "apiKeyEnv", "");
                if (ttsKey.isBlank() && !keyEnv.isBlank())
                    ttsKey = java.util.Optional.ofNullable(System.getenv(keyEnv)).orElse("");
                if (ttsProvider.equalsIgnoreCase("gemini")) {
                    TTS_PROVIDER = new GeminiTtsProvider(ttsKey, ttsModel, ttsVoice,
                            java.time.Duration.ofSeconds(ttsTimeout));
                    LOGGER.info("ForeverLive Gemini TTS ({}, voice={}) configured", ttsModel, ttsVoice);
                } else if (ttsProvider.equalsIgnoreCase("edge") || ttsProvider.equalsIgnoreCase("edge-tts")) {
                    TTS_PROVIDER = new EdgeTtsProvider(ttsVoice,
                            jsonString(tts, "pythonExecutable", "python"),
                            jsonString(tts, "ffmpegExecutable", "ffmpeg"),
                            java.time.Duration.ofSeconds(ttsTimeout));
                    LOGGER.info("ForeverLive Edge TTS ({}) configured", ttsVoice);
                } else {
                    String ttsEndpoint = jsonString(tts, "endpoint", "");
                    if (!ttsEndpoint.isBlank() && (ttsProvider.equalsIgnoreCase("openai-compatible")
                            || ttsProvider.equalsIgnoreCase("openai"))) {
                        TTS_PROVIDER = new OpenAiCompatibleTtsProvider(java.net.URI.create(ttsEndpoint),
                                ttsModel, ttsVoice, ttsKey, java.time.Duration.ofSeconds(ttsTimeout));
                        LOGGER.info("ForeverLive TTS provider {} ({}) configured", ttsProvider, ttsVoice);
                    } else LOGGER.warn("TTS is disabled: unsupported provider or missing endpoint");
                }
            }
            LOGGER.info("ForeverLive dialogue provider {} ({}) enabled={}", provider, model, enabled);
        } catch (Exception exception) {
            LLM_GATEWAY = null;
            STT_PROVIDER = null;
            TTS_PROVIDER = null;
            LOGGER.error("Could not load ForeverLive provider config at {}", PROVIDER_CONFIG_PATH, exception);
        }
    }

    private static String jsonString(JsonObject object, String key, String fallback) {
        return object.has(key) && object.get(key).isJsonPrimitive()
                ? object.get(key).getAsString() : fallback;
    }

    private static void handleNpcDialogue(net.minecraft.server.level.ServerPlayer player,
                                          NpcDialogueRequestPayload payload) {
        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        String text = payload.text() == null ? "" : payload.text().trim();
        if (text.isBlank() || text.length() > 1800) return;
        long now = level.getGameTime();
        long nextAllowed = DIALOGUE_COOLDOWNS.getOrDefault(player.getUUID(), 0L);
        if (now < nextAllowed) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Подожди немного перед следующим сообщением."));
            return;
        }
        DIALOGUE_COOLDOWNS.put(player.getUUID(), now + 40L);
        final long voiceGeneration = invalidateVoiceTurn(player.getUUID());
        var entity = level.getEntity(payload.entityId());
        if (!(entity instanceof NpcEntity npc) || !npc.isAlive()
                || player.distanceToSqr(npc) > 64.0 || !player.hasLineOfSight(npc)) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("NPC слишком далеко или не виден."));
            return;
        }
        if (LLM_GATEWAY == null) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Диалоговый провайдер не настроен. Проверь config/foreverlive/providers.json."));
            return;
        }
        String context = "NPC name: " + npc.getNpcName()
                + "\\nStable actor id: " + npc.actorId()
                + "\\nCurrent hunger: " + npc.getNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.HUNGER)
                + "\\nCurrent thirst: " + npc.getNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.THIRST)
                + "\\nCurrent position: " + npc.blockPosition().getX() + ","
                + npc.blockPosition().getY() + "," + npc.blockPosition().getZ()
                + "\\nOnly propose WALK_TO when the player explicitly asks you to go somewhere and gives a concrete destination. "
                + "WALK_TO target must be x,y,z within 32 blocks. Other operation types are proposals only and will not execute.";
        java.util.List<foreverlive.modid.domain.memory.MemoryFact> rememberedFacts = new java.util.ArrayList<>();
        for (foreverlive.modid.npc.components.memory.MemoryCategory category
                : foreverlive.modid.npc.components.memory.MemoryCategory.values()) {
            rememberedFacts.addAll(npc.agentState().memory().facts(category.name()));
        }
        context = LlmContextAssembler.assemble(npc.actorId().toString(), text, now,
                context, rememberedFacts, 6000);
        var turn = new LlmTurn(npc.actorId().toString(), npc.getNpcName(), player.getUUID().toString(),
                text, context, payload.conversationId(), now);
        final Object audioLock = new Object();
        final java.util.concurrent.atomic.AtomicInteger sequence = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.CompletableFuture<Void>[] audioChain = new java.util.concurrent.CompletableFuture[]{
                java.util.concurrent.CompletableFuture.completedFuture(null)};
        java.util.function.Consumer<String> onSentence = sentence -> {
            if (sentence == null || sentence.isBlank()) return;
            level.getServer().execute(() -> {
                if (!isCurrentVoiceTurn(player.getUUID(), voiceGeneration)
                        || !npc.isAlive() || player.isRemoved() || player.level() != level) return;
                npc.speak(sentence, 100);
                if (TTS_PROVIDER == null) {
                    player.sendSystemMessage(net.minecraft.network.chat.Component.literal("<" + npc.getNpcName() + "> " + sentence));
                }
            });
            if (TTS_PROVIDER == null) return;
            synchronized (audioLock) {
                int chunkSequence = sequence.getAndIncrement();
                audioChain[0] = audioChain[0].thenCompose(ignored -> {
                    if (!isCurrentVoiceTurn(player.getUUID(), voiceGeneration))
                        return java.util.concurrent.CompletableFuture.completedFuture(null);
                    return TTS_PROVIDER.synthesize(sentence)
                        .thenAccept(wav -> level.getServer().execute(() -> {
                            if (isCurrentVoiceTurn(player.getUUID(), voiceGeneration) && !player.isRemoved() && player.level() == level) {
                                ServerPlayNetworking.send(player, new NpcSpeechAudioPayload(
                                        payload.entityId(), payload.conversationId(), chunkSequence, false, sentence, wav));
                            }
                        })).exceptionally(ttsError -> {
                            LOGGER.warn("TTS chunk {} failed: {}", chunkSequence, ttsError.getClass().getSimpleName());
                            level.getServer().execute(() -> {
                                if (isCurrentVoiceTurn(player.getUUID(), voiceGeneration) && !player.isRemoved() && player.level() == level) {
                                    ServerPlayNetworking.send(player, new NpcSpeechAudioPayload(
                                            payload.entityId(), payload.conversationId(), chunkSequence, false, sentence, new byte[0]));
                                }
                            });
                            return null;
                        });
                });
            }
        };
        LLM_GATEWAY.stream(turn, onSentence).whenComplete((reply, error) -> {
            if (!isCurrentVoiceTurn(player.getUUID(), voiceGeneration)) return;
            if (reply != null) {
                level.getServer().execute(() -> {
                    if (!isCurrentVoiceTurn(player.getUUID(), voiceGeneration)
                            || !npc.isAlive() || player.isRemoved() || player.level() != level) return;
                    try {
                        var operations = LlmOperationValidator.validate(reply.operations());
                        for (var operation : operations) {
                            if (operation.kind() != ValidatedNpcOperation.Kind.WALK_TO) continue;
                            String[] xyz = operation.target().split(",");
                            if (xyz.length != 3) continue;
                            int x = Integer.parseInt(xyz[0].trim());
                            int y = Integer.parseInt(xyz[1].trim());
                            int z = Integer.parseInt(xyz[2].trim());
                            var destination = new net.minecraft.core.BlockPos(x, y, z);
                            if (npc.blockPosition().distSqr(destination) <= 1024.0
                                    && level.isInWorldBounds(destination)
                                    && level.getWorldBorder().isWithinBounds(destination))
                                npc.getNavigation().moveTo(x + 0.5, y, z + 0.5, 1.0);
                        }
                    } catch (RuntimeException invalid) {
                        LOGGER.warn("Rejected streamed NPC operations: {}", invalid.getClass().getSimpleName());
                    }
                });
            } else if (error != null) {
                level.getServer().execute(() -> player.sendSystemMessage(
                        net.minecraft.network.chat.Component.literal("NPC не смог сформировать ответ.")));
            }
            if (TTS_PROVIDER != null) {
                synchronized (audioLock) {
                    audioChain[0] = audioChain[0].thenRun(() -> level.getServer().execute(() -> {
                        if (isCurrentVoiceTurn(player.getUUID(), voiceGeneration) && !player.isRemoved() && player.level() == level) {
                            ServerPlayNetworking.send(player, new NpcSpeechAudioPayload(
                                    payload.entityId(), payload.conversationId(), sequence.get(), true, "", new byte[0]));
                        }
                    }));
                }
            }
        });
    }

}