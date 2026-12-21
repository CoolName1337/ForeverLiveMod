package foreverlive.modid.client;

import foreverlive.modid.ModEntities;
import foreverlive.modid.S2C.BulkNpcStatePayload;
import foreverlive.modid.S2C.ObservabilityPayload;
import foreverlive.modid.S2C.WorkMarketPayload;
import foreverlive.modid.S2C.NpcDialogueResponsePayload;
import foreverlive.modid.entities.NpcEntity;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;

public class ForeverliveClient implements ClientModInitializer {
    private static boolean useKeyWasDown;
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

        ClientPlayNetworking.registerGlobalReceiver(NpcDialogueResponsePayload.ID, (payload, context) ->
                context.client().execute(() -> NpcDialogueScreen.accept(payload)));

        ClientPlayNetworking.registerGlobalReceiver(ObservabilityPayload.ID, (payload, context) ->
                context.client().execute(() -> ObservabilityDashboardScreen.accept(payload)));

        ClientPlayNetworking.registerGlobalReceiver(WorkMarketPayload.ID, (payload, context) ->
                context.client().execute(() -> ObservabilityDashboardScreen.acceptMarket(payload)));

        // Open the read-only dashboard with the normal use/interact key while targeting an NPC.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean useKeyDown = client.options.keyUse.isDown();
            if (useKeyDown && !useKeyWasDown && client.screen == null
                    && client.hitResult instanceof EntityHitResult hit
                    && hit.getEntity() instanceof NpcEntity) {
                client.setScreen(new NpcDialogueScreen((NpcEntity) hit.getEntity()));
            }
            useKeyWasDown = useKeyDown;
        });

        // Client-only command; it opens diagnostics but cannot issue NPC behavior commands.
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("foreverlive")
                        .then(ClientCommands.literal("jobboard").executes(context -> {
                            Minecraft.getInstance().setScreen(new ObservabilityDashboardScreen());
                            return 1;
                        }))
                        .then(ClientCommands.literal("dashboard").executes(context -> {
                            Minecraft.getInstance().setScreen(new ObservabilityDashboardScreen());
                            return 1;
                        }))));
    }
}