package foreverlive.modid.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import foreverlive.modid.ModEntities;
import foreverlive.modid.S2C.BulkNpcStatePayload;
import foreverlive.modid.S2C.ObservabilityPayload;
import foreverlive.modid.entities.NpcEntity;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.commands.Commands;
import net.minecraft.world.entity.Entity;

public class ForeverliveClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRenderers.register(ModEntities.NPC, NpcRenderer::new);

        ClientPlayNetworking.registerGlobalReceiver(BulkNpcStatePayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                var world = context.client().level;
                if (world == null) return;
                payload.updates().forEach((entityId, stateData) -> {
                    Entity entity = world.getEntity(entityId);
                    if (entity instanceof NpcEntity npc) npc.syncTracker.updateClientState(stateData);
                });
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ObservabilityPayload.ID, (payload, context) ->
                context.client().execute(() -> ObservabilityDashboardScreen.accept(payload)));

        // Client-only command; it opens diagnostics but cannot issue NPC behavior commands.
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(Commands.literal("foreverlive")
                        .then(Commands.literal("dashboard").executes(context -> {
                            Minecraft.getInstance().setScreen(new ObservabilityDashboardScreen());
                            return 1;
                        }))));
    }
}