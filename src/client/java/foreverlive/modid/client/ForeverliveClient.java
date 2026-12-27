package foreverlive.modid.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import foreverlive.modid.ModEntities;
import foreverlive.modid.S2C.BulkNpcStatePayload;
import foreverlive.modid.S2C.ObservabilityPayload;
import foreverlive.modid.S2C.WorkMarketPayload;
import foreverlive.modid.S2C.NpcDialogueRequestPayload;
import foreverlive.modid.S2C.NpcDialogueResponsePayload;
import foreverlive.modid.entities.NpcEntity;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Screenless player-facing interaction: target an NPC and use /fltalk <message>. */
public class ForeverliveClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRenderers.register(ModEntities.NPC, NpcRenderer::new);
        PushToTalk.register();
        SpeechAudioPlayer.register();

        ClientPlayNetworking.registerGlobalReceiver(NpcDialogueResponsePayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (client.player == null || client.level == null || payload.speech().isBlank()) return;
                    Entity entity = client.level.getEntity(payload.entityId());
                    String speaker = entity instanceof NpcEntity npc ? npc.getNpcName() : "NPC";
                    client.player.sendSystemMessage(Component.literal("<" + speaker + "> " + payload.speech()));
                }));

        ClientPlayNetworking.registerGlobalReceiver(BulkNpcStatePayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    var world = context.client().level;
                    if (world == null) return;
                    payload.updates().forEach((entityId, stateData) -> {
                        Entity entity = world.getEntity(entityId);
                        if (entity instanceof NpcEntity npc) npc.syncTracker.updateClientState(stateData);
                    });
                }));

        ClientPlayNetworking.registerGlobalReceiver(ObservabilityPayload.ID, (payload, context) ->
                context.client().execute(() -> ObservabilityDashboardScreen.accept(payload)));
        ClientPlayNetworking.registerGlobalReceiver(WorkMarketPayload.ID, (payload, context) ->
                context.client().execute(() -> ObservabilityDashboardScreen.acceptMarket(payload)));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("fltalk")
                        .then(ClientCommands.argument("message", StringArgumentType.greedyString())
                                .executes(context -> {
                                    Minecraft client = Minecraft.getInstance();
                                    if (client.player == null) return 0;
                                    NpcEntity npc = findDialogueTarget(client);
                                    if (npc == null) {
                                        context.getSource().sendFeedback(
                                                Component.literal("Рядом нет NPC в направлении взгляда (дальность 8 блоков)."));
                                        return 0;
                                    }
                                    String message = StringArgumentType.getString(context, "message").trim();
                                    if (message.isBlank() || message.length() > 1800) return 0;
                                    SpeechAudioPlayer.cancelAll();
                                    ClientPlayNetworking.send(new NpcDialogueRequestPayload(
                                            npc.getId(), message, UUID.randomUUID().toString()));
                                    context.getSource().sendFeedback(
                                            Component.literal("Вы → " + npc.getNpcName() + ": " + message));
                                    return 1;
                                }))));
    }

    /** Uses the exact hit NPC when possible, otherwise selects the best visible NPC near the look ray. */
    static NpcEntity findDialogueTarget(Minecraft client) {
        if (client.player == null || client.level == null) return null;
        if (client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof NpcEntity npc
                && npc.isAlive() && client.player.distanceToSqr(npc) <= 64.0
                && client.player.hasLineOfSight(npc)) return npc;

        var player = client.player;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F).normalize();
        NpcEntity best = null;
        double bestScore = -Double.MAX_VALUE;
        for (NpcEntity candidate : client.level.getEntitiesOfClass(NpcEntity.class,
                player.getBoundingBox().inflate(8.0), NpcEntity::isAlive)) {
            Vec3 offset = candidate.getBoundingBox().getCenter().subtract(eye);
            double distance = offset.length();
            if (distance < 0.1 || distance > 8.0 || !player.hasLineOfSight(candidate)) continue;
            double alignment = offset.scale(1.0 / distance).dot(look);
            if (alignment < 0.78) continue; // roughly a 38-degree view cone
            double score = alignment * 3.0 - distance * 0.08;
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }
}
