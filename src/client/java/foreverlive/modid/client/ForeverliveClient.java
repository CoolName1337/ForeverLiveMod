package foreverlive.modid.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import foreverlive.modid.ModEntities;
import foreverlive.modid.S2C.BulkNpcStatePayload;
import foreverlive.modid.S2C.ObservabilityPayload;
import foreverlive.modid.S2C.WorkMarketPayload;
import foreverlive.modid.S2C.NpcDialogueRequestPayload;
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

import java.util.UUID;

/** Screenless player-facing interaction: target an NPC and use /fltalk <message>. */
public class ForeverliveClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRenderers.register(ModEntities.NPC, NpcRenderer::new);
        PushToTalk.register();
        SpeechAudioPlayer.register();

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
                                    if (!(client.hitResult instanceof EntityHitResult hit)
                                            || !(hit.getEntity() instanceof NpcEntity npc)) {
                                        context.getSource().sendFeedback(
                                                Component.literal("Посмотри на NPC, с которым хочешь поговорить."));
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
}
