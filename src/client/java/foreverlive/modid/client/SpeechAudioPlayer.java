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

/** Plays sentence WAV packets in sequence and supports immediate interruption. */
final class SpeechAudioPlayer {
    private static final Map<String, Playback> ACTIVE = new ConcurrentHashMap<>();
    private SpeechAudioPlayer() {}

    static void cancelAll() {
        for (Playback playback : ACTIVE.values()) playback.cancel();
    }

    static void register() {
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
        volatile SourceDataLine currentLine;
        final Thread worker;
        int expected;

        Playback(String key) {
            this.key = key;
            worker = new Thread(this::run, "ForeverLive-TTS-playback");
            worker.setDaemon(true);
            worker.start();
        }

        void offer(NpcSpeechAudioPayload packet) {
            if (!closed) queue.offer(packet);
        }

        void cancel() {
            closed = true;
            SourceDataLine line = currentLine;
            if (line != null) {
                try { line.stop(); line.flush(); line.close(); } catch (Exception ignored) {}
            }
            worker.interrupt();
            queue.clear();
            ACTIVE.remove(key, this);
        }

        void run() {
            try {
                while (!closed) {
                    NpcSpeechAudioPayload packet = queue.take();
                    if (packet.sequence() < expected) continue;
                    if (packet.sequence() != expected) {
                        queue.offer(packet);
                        Thread.sleep(30);
                        continue;
                    }
                    // Text is delivered immediately through NpcDialogueResponsePayload.
                    byte[] audio = packet.wavAudio();
                    if (audio.length > 0 && !closed) play(audio);
                    expected++;
                    if (packet.last()) break;
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception exception) {
                if (!closed) Minecraft.getInstance().execute(() ->
                        Minecraft.getInstance().gui.setOverlayMessage(
                                net.minecraft.network.chat.Component.literal(
                                        "Не удалось воспроизвести голос NPC."), false));
            } finally {
                closed = true;
                ACTIVE.remove(key, this);
            }
        }

        void showText(NpcSpeechAudioPayload packet) {
            Minecraft.getInstance().execute(() -> {
                var client = Minecraft.getInstance();
                if (closed || client.player == null || client.level == null) return;
                var entity = client.level.getEntity(packet.entityId());
                String speaker = entity instanceof foreverlive.modid.entities.NpcEntity npc
                        ? npc.getNpcName() : "NPC";
                client.player.sendSystemMessage(
                        net.minecraft.network.chat.Component.literal("<" + speaker + "> " + packet.text()));
            });
        }

        void play(byte[] wav) throws Exception {
            try (AudioInputStream stream = AudioSystem.getAudioInputStream(new ByteArrayInputStream(wav))) {
                var format = stream.getFormat();
                try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
                    currentLine = line;
                    if (closed) return;
                    line.open(format);
                    line.start();
                    byte[] buffer = new byte[4096];
                    int read;
                    while (!closed && (read = stream.read(buffer)) >= 0) {
                        if (read > 0) line.write(buffer, 0, read);
                    }
                    if (!closed) line.drain();
                    currentLine = null;
                } finally {
                    currentLine = null;
                }
            }
        }
    }
}
