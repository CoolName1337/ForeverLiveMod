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
import foreverlive.modid.voice.VoiceProviderRegistry;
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
    // Short-lived, bounded conversation memory scoped to one player + one NPC.
    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.ArrayDeque<String>> DIALOGUE_HISTORY =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static String appendUserHistory(String key, String text) {
        var history = DIALOGUE_HISTORY.computeIfAbsent(key, ignored -> new java.util.ArrayDeque<>());
        synchronized (history) {
            history.addLast("Player: " + text);
            trimHistory(history);
            return String.join("\\n", history);
        }
    }

    private static void appendAssistantHistory(String key, String text) {
        if (text == null || text.isBlank()) return;
        var history = DIALOGUE_HISTORY.computeIfAbsent(key, ignored -> new java.util.ArrayDeque<>());
        synchronized (history) {
            history.addLast("NPC: " + text.trim());
            trimHistory(history);
        }
    }

    private static void trimHistory(java.util.ArrayDeque<String> history) {
        while (history.size() > 12) history.removeFirst();
        int chars = history.stream().mapToInt(String::length).sum();
        while (chars > 3200 && history.size() > 2) {
            String removed = history.removeFirst();
            chars -= removed.length();
        }
    }

    private static void loadLlmConfig() {
        try {
            Files.createDirectories(PROVIDER_CONFIG_PATH.getParent());
            if (!Files.exists(PROVIDER_CONFIG_PATH)) {
                String example = """
                        {
                          "enabled": true,
                          "credentials": {
                            "google": "",
                            "openai": "",
                            "elevenlabs": ""
                          },
                          "providers": {
                            "llm": {
                              "gemini": {
                                "type": "openai-compatible",
                                "endpoint": "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                                "model": "gemini-3.5-flash-lite",
                                "apiKeyRef": "google",
                                "routingTier": "economy",
                                "routingPriority": 10,
                                "timeoutSeconds": 25,
                                "maxOutputTokens": 220
                              },
                              "openai": {
                                "type": "openai-compatible",
                                "endpoint": "https://api.openai.com/v1/chat/completions",
                                "model": "gpt-5.6-luna",
                                "apiKeyRef": "openai",
                                "routingTier": "premium",
                                "routingPriority": 10,
                                "timeoutSeconds": 25,
                                "maxOutputTokens": 220
                              },
                              "local": {
                                "type": "local",
                                "endpoint": "http://127.0.0.1:11434/v1/chat/completions",
                                "model": "qwen2.5:7b",
                                "routingTier": "economy",
                                "routingPriority": 20,
                                "timeoutSeconds": 45,
                                "maxOutputTokens": 220
                              }
                            },
                            "stt": {
                              "whisper": {
                                "type": "whisper",
                                "endpoint": "https://api.openai.com/v1/audio/transcriptions",
                                "model": "gpt-transcribe",
                                "apiKeyRef": "openai",
                                "timeoutSeconds": 25
                              },
                              "gemini": {
                                "type": "gemini",
                                "model": "gemini-3.5-flash-lite",
                                "apiKeyRef": "google",
                                "timeoutSeconds": 25
                              }
                            },
                            "tts": {
                              "edge": {
                                "type": "edge",
                                "voice": "ru-RU-DmitryNeural",
                                "pythonExecutable": "python",
                                "ffmpegExecutable": "ffmpeg",
                                "timeoutSeconds": 35
                              },
                              "elevenlabs": {
                                "type": "elevenlabs",
                                "voice": "YOUR_ELEVENLABS_VOICE_ID",
                                "model": "eleven_flash_v2_5",
                                "apiKeyRef": "elevenlabs",
                                "timeoutSeconds": 35
                              },
                              "gemini": {
                                "type": "gemini",
                                "model": "gemini-3.8-flash-tts",
                                "voice": "Kore",
                                "apiKeyRef": "google",
                                "timeoutSeconds": 35
                              }
                            }
                          },
                          "pipeline": {
                            "llm": ["gemini", "openai", "local"],
                            "stt": ["whisper", "gemini"],
                            "tts": ["edge"]
                          }
                        }
                        """;
                Files.writeString(PROVIDER_CONFIG_PATH, example);
            }
            JsonObject root = JsonParser.parseString(Files.readString(PROVIDER_CONFIG_PATH)).getAsJsonObject();
            VoiceProviderRegistry.Runtime providers = VoiceProviderRegistry.load(root);
            LLM_GATEWAY = providers.llm();
            STT_PROVIDER = providers.stt();
            TTS_PROVIDER = providers.tts();
            LOGGER.info("ForeverLive provider pipeline loaded: LLM={}, STT={}, TTS={}",
                    LLM_GATEWAY != null, STT_PROVIDER != null, TTS_PROVIDER != null);
        } catch (Exception exception) {
            LLM_GATEWAY = null;
            STT_PROVIDER = null;
            TTS_PROVIDER = null;
            LOGGER.error("Could not load ForeverLive provider config at {}", PROVIDER_CONFIG_PATH, exception);
        }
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
                context, rememberedFacts, 5200);
        String historyKey = player.getUUID() + ":" + npc.actorId();
        String recentDialogue = appendUserHistory(historyKey, text);
        context += "\\nRecent conversation (oldest first; use this to resolve references and maintain continuity):\\n"
                + recentDialogue;
        var turn = new LlmTurn(npc.actorId().toString(), npc.getNpcName(), player.getUUID().toString(),
                text, context, payload.conversationId(), now);
        final java.util.concurrent.atomic.AtomicInteger sequence = new java.util.concurrent.atomic.AtomicInteger();
        final StringBuilder emittedSpeech = new StringBuilder();
        // Synthesize independent sentence chunks concurrently. The client reorders packets by sequence,
        // so slow synthesis of one chunk no longer blocks every later chunk.
        final java.util.List<java.util.concurrent.CompletableFuture<Void>> audioTasks =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.function.Consumer<String> onSentence = sentence -> {
            if (sentence == null || sentence.isBlank()) return;
            synchronized (emittedSpeech) {
                if (emittedSpeech.length() > 0) emittedSpeech.append(' ');
                emittedSpeech.append(sentence);
            }
            // Send text to chat immediately as soon as the LLM completes a sentence;
            // do not make chat visibility wait for remote TTS synthesis.
            level.getServer().execute(() -> {
                if (!isCurrentVoiceTurn(player.getUUID(), voiceGeneration)
                        || !npc.isAlive() || player.isRemoved() || player.level() != level) return;
                npc.speak(sentence, 100);
                ServerPlayNetworking.send(player, new NpcDialogueResponsePayload(
                        payload.entityId(), sentence, "", true));
            });
            if (TTS_PROVIDER == null) return;
            int chunkSequence = sequence.getAndIncrement();
            java.util.concurrent.CompletableFuture<Void> task =
                    java.util.concurrent.CompletableFuture.completedFuture(null).thenCompose(ignored -> {
                if (!isCurrentVoiceTurn(player.getUUID(), voiceGeneration))
                    return java.util.concurrent.CompletableFuture.completedFuture(null);
                return TTS_PROVIDER.synthesize(sentence)
                    .thenAccept(wav -> level.getServer().execute(() -> {
                        if (isCurrentVoiceTurn(player.getUUID(), voiceGeneration) && !player.isRemoved() && player.level() == level) {
                            ServerPlayNetworking.send(player, new NpcSpeechAudioPayload(
                                    payload.entityId(), payload.conversationId(), chunkSequence, false, sentence, wav));
                        }
                    })).exceptionally(ttsError -> {
                        Throwable cause = ttsError;
                        while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
                        LOGGER.warn("[VOICE][TTS] chunk={} failed cause={} message={}", chunkSequence,
                                cause.getClass().getSimpleName(), cause.getMessage());
                        level.getServer().execute(() -> {
                            if (isCurrentVoiceTurn(player.getUUID(), voiceGeneration) && !player.isRemoved() && player.level() == level) {
                                ServerPlayNetworking.send(player, new NpcSpeechAudioPayload(
                                        payload.entityId(), payload.conversationId(), chunkSequence, false, sentence, new byte[0]));
                            }
                        });
                        return null;
                    });
            });
            audioTasks.add(task);
        };
        LLM_GATEWAY.stream(turn, onSentence).whenComplete((reply, error) -> {
            if (!isCurrentVoiceTurn(player.getUUID(), voiceGeneration)) return;
            if (reply != null) {
                String assistantText;
                synchronized (emittedSpeech) {
                    assistantText = emittedSpeech.toString().trim();
                }
                if (!assistantText.isBlank() && (!reply.fallback()
                        || "recovered-partial-json".equals(reply.providerId()))) {
                    appendAssistantHistory(historyKey, assistantText);
                }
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
                java.util.concurrent.CompletableFuture.allOf(
                        audioTasks.toArray(java.util.concurrent.CompletableFuture[]::new))
                        .whenComplete((ignored, audioError) -> level.getServer().execute(() -> {
                            if (isCurrentVoiceTurn(player.getUUID(), voiceGeneration)
                                    && !player.isRemoved() && player.level() == level) {
                                ServerPlayNetworking.send(player, new NpcSpeechAudioPayload(
                                        payload.entityId(), payload.conversationId(), sequence.get(), true, "", new byte[0]));
                            }
                        }));
            }
        });
    }

}