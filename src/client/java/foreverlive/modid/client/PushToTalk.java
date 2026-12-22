package foreverlive.modid.client;

import foreverlive.modid.S2C.NpcVoiceRequestPayload;
import foreverlive.modid.S2C.NpcVoiceCancelPayload;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.voice.PcmWav;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayOutputStream;
import java.util.UUID;

/** Hold V to record a short, local microphone clip; release to upload it to the server. */
final class PushToTalk {
    private static final int KEY = GLFW.GLFW_KEY_V;
    private static boolean wasDown;
    private static Capture active;

    private PushToTalk() {}

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean down = client.player != null && client.screen == null
                    && GLFW.glfwGetKey(client.getWindow().handle(), KEY) == GLFW.GLFW_PRESS;
            if (down && !wasDown) begin(client);
            if (!down && wasDown) finish(client);
            wasDown = down;
        });
    }

    private static void begin(Minecraft client) {
        // A new utterance interrupts any previous NPC voice immediately on this client.
        SpeechAudioPlayer.cancelAll();
        if (client.player != null) ClientPlayNetworking.send(new NpcVoiceCancelPayload());
        NpcEntity npc = ForeverliveClient.findDialogueTarget(client);
        if (npc == null) {
            if (client.player != null)
                client.gui.setOverlayMessage(Component.literal("Нет NPC рядом в направлении взгляда (8 блоков)."), false);
            return;
        }
        Capture capture = new Capture(npc.getId());
        active = capture;
        if (client.player != null)
            client.gui.setOverlayMessage(Component.literal("Запись… отпусти V, чтобы отправить голос NPC."), false);
        capture.thread = new Thread(() -> record(capture), "ForeverLive-microphone");
        capture.thread.setDaemon(true);
        capture.thread.start();
    }

    private static void finish(Minecraft client) {
        Capture capture = active;
        active = null;
        if (capture == null) return;
        capture.stopping = true;
        TargetDataLine line = capture.line;
        if (line != null) {
            try { line.stop(); line.close(); } catch (Exception ignored) {}
        }
        Thread worker = capture.thread;
        if (worker != null) {
            try { worker.join(250); } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
        if (client.player != null)
            client.gui.setOverlayMessage(Component.literal("Обрабатываю голосовое сообщение…"), false);
    }

    private static void record(Capture capture) {
        try {
            AudioFormat format = new AudioFormat(PcmWav.SAMPLE_RATE, 16, 1, true, false);
            TargetDataLine line = AudioSystem.getTargetDataLine(format);
            capture.line = line;
            line.open(format, 4096);
            line.start();
            ByteArrayOutputStream pcm = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            long deadline = System.nanoTime() + PcmWav.MAX_SECONDS * 1_000_000_000L;
            while (!capture.stopping && System.nanoTime() < deadline) {
                int read = line.read(buffer, 0, buffer.length);
                if (read > 0) {
                    if (pcm.size() + read > PcmWav.SAMPLE_RATE * 2 * PcmWav.MAX_SECONDS) break;
                    pcm.write(buffer, 0, read);
                }
            }
            line.stop();
            line.close();
            if (pcm.size() >= PcmWav.SAMPLE_RATE / 2) {
                byte[] wav = PcmWav.encode(pcm.toByteArray());
                Minecraft.getInstance().execute(() -> {
                    if (Minecraft.getInstance().player != null)
                        ClientPlayNetworking.send(new NpcVoiceRequestPayload(
                                capture.entityId, wav, UUID.randomUUID().toString()));
                });
            } else {
                Minecraft.getInstance().execute(() -> {
                    if (Minecraft.getInstance().player != null)
                        Minecraft.getInstance().gui.setOverlayMessage(
                                Component.literal("Запись слишком короткая или превышает лимит."), false);
                });
            }
        } catch (Exception exception) {
            if (capture.stopping) return;
            Minecraft.getInstance().execute(() -> {
                if (Minecraft.getInstance().player != null)
                    Minecraft.getInstance().gui.setOverlayMessage(
                            Component.literal("Микрофон недоступен: " + exception.getClass().getSimpleName()), false);
            });
        } finally {
            capture.line = null;
        }
    }

    private static final class Capture {
        final int entityId;
        volatile boolean stopping;
        volatile TargetDataLine line;
        Thread thread;
        Capture(int entityId) { this.entityId = entityId; }
    }
}
