package foreverlive.modid.client;

import foreverlive.modid.S2C.NpcSpeechAudioPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.ByteArrayInputStream;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;

/** Plays sentence WAV packets in sequence on a dedicated daemon thread per NPC conversation. */
final class SpeechAudioPlayer {
    private static final Map<String, Playback> ACTIVE = new ConcurrentHashMap<>();
    private SpeechAudioPlayer() {}

    static void cancelAll() {\n        for (Playback playback : ACTIVE.values()) playback.cancel();\n    }\n\n    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(NpcSpeechAudioPayload.ID, (payload, context) -> {
            String key = payload.entityId() + ":" + payload.conversationId();
            Playback playback = ACTIVE.computeIfAbsent(key, ignored -> new Playback(key));
            playback.offer(payload);
        });
    }

    private static final class Playback {
        final String key;
        final PriorityBlockingQueue<NpcSpeechAudioPayload> queue =
                new PriorityBlockingQueue<>(8, Comparator.comparingInt(NpcSpeechAudioPayload::sequence));
        volatile boolean closed;
        int expected;
        Playback(String key) {
            this.key = key;
            Thread worker = new Thread(this::run, "ForeverLive-TTS-playback");
            worker.setDaemon(true);
            worker.start();
        }
        void cancel() {\n            closed = true;\n            SourceDataLine line = currentLine;\n            if (line != null) { try { line.stop(); line.flush(); line.close(); } catch (Exception ignored) {} }\n            Thread worker = thread;\n            if (worker != null) worker.interrupt();\n            queue.clear();\n            ACTIVE.remove(key, this);\n        }\n        Thread thread;\n        void offer(NpcSpeechAudioPayload packet) {
            if (!closed) queue.offer(packet);
        }
        void run() {
            try {
                while (!closed) {
                    NpcSpeechAudioPayload packet = queue.take();
                    if (packet.sequence() < expected) continue;
                    if (packet.sequence() != expected) {
                        // UDP-like reordering is not expected on the reliable game connection.
                        // Wait briefly for the missing chunk instead of playing out of order.
                        queue.offer(packet);
                        Thread.sleep(30);
                        continue;
                    }
                    if (!packet.text().isBlank()) showText(packet);
                    if (packet.wavAudio().length > 0) play(packet.wavAudio());
                    expected++;
                    if (packet.last()) break;
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception exception) {
                Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.setOverlayMessage(
                        net.minecraft.network.chat.Component.literal("Не удалось воспроизвести голос NPC."), false));
            } finally {
                closed = true;
                ACTIVE.remove(key, this);
            }
        }
        void showText(NpcSpeechAudioPayload packet) {
            Minecraft.getInstance().execute(() -> {
                var client = Minecraft.getInstance();
                if (client.player == null || client.level == null) return;
                var entity = client.level.getEntity(packet.entityId());
                String speaker = entity instanceof foreverlive.modid.entities.NpcEntity npc
                        ? npc.getNpcName() : "NPC";
                client.player.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("<" + speaker + "> " + packet.text()), false);
            });
        }
        void play(byte[] wav) throws Exception {
            try (AudioInputStream stream = AudioSystem.getAudioInputStream(new ByteArrayInputStream(wav))) {
                var format = stream.getFormat();
                try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
                    line.open(format);
                    line.start();
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = stream.read(buffer)) >= 0) line.write(buffer, 0, read);
                    line.drain();
                }
            }
        }
    }
}
