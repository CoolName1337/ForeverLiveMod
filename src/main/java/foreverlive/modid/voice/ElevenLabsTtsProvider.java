package foreverlive.modid.voice;

import com.google.gson.JsonObject;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** Native ElevenLabs TTS adapter. Requests raw 24 kHz PCM and wraps it as WAV in Java. */
public final class ElevenLabsTtsProvider implements TtsProvider {
    private final String apiKey;
    private final String voiceId;
    private final String model;
    private final Duration timeout;
    private final HttpClient client;

    public ElevenLabsTtsProvider(String apiKey, String voiceId, String model, Duration timeout) {
        if (apiKey == null || apiKey.isBlank()) throw new IllegalArgumentException("ElevenLabs API key is required");
        if (voiceId == null || voiceId.isBlank() || voiceId.contains("/") || voiceId.contains("?"))
            throw new IllegalArgumentException("A valid ElevenLabs voice ID is required");
        this.apiKey = apiKey.trim();
        this.voiceId = voiceId.trim();
        this.model = model == null || model.isBlank() ? "eleven_flash_v2_5" : model.trim();
        this.timeout = timeout == null ? Duration.ofSeconds(35) : timeout;
        if (this.timeout.isNegative() || this.timeout.isZero()) throw new IllegalArgumentException("Invalid TTS timeout");
        this.client = HttpClient.newBuilder().connectTimeout(this.timeout).build();
    }

    @Override public CompletableFuture<byte[]> synthesize(String text) {
        String input = text == null ? "" : text.trim();
        if (input.isEmpty() || input.length() > 500)
            return CompletableFuture.failedFuture(new IllegalArgumentException("TTS chunk length is invalid"));
        return client.sendAsync(request(input), HttpResponse.BodyHandlers.ofByteArray()).thenApply(response -> {
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new IllegalStateException("ElevenLabs TTS returned HTTP " + response.statusCode());
            byte[] pcm = response.body();
            if (pcm == null || pcm.length < 2 || pcm.length > 524244 || (pcm.length % 2) != 0)
                throw new IllegalStateException("ElevenLabs returned invalid or oversized PCM audio");
            byte[] wav = pcmToWav(pcm, 24000);
            if (wav.length > 524288) throw new IllegalStateException("ElevenLabs WAV exceeds the voice packet limit");
            return wav;
        });
    }

    private HttpRequest request(String text) {
        JsonObject body = new JsonObject();
        body.addProperty("text", text);
        body.addProperty("model_id", model);
        URI endpoint = URI.create("https://api.elevenlabs.io/v1/text-to-speech/" + voiceId + "?output_format=pcm_24000");
        return HttpRequest.newBuilder(endpoint).timeout(timeout)
                .header("xi-api-key", apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/octet-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
    }

    private static byte[] pcmToWav(byte[] pcm, int sampleRate) {
        ByteBuffer out = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        out.put(new byte[]{'R','I','F','F'}).putInt(36 + pcm.length);
        out.put(new byte[]{'W','A','V','E','f','m','t',' '}).putInt(16);
        out.putShort((short)1).putShort((short)1).putInt(sampleRate);
        out.putInt(sampleRate * 2).putShort((short)2).putShort((short)16);
        out.put(new byte[]{'d','a','t','a'}).putInt(pcm.length).put(pcm);
        return out.array();
    }
}
