package foreverlive.modid.voice;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;

/** Native Java Gemini speech generation. No Python, FFmpeg or external executable required. */
public final class GeminiTtsProvider implements TtsProvider {
    private final String apiKey, model, voice;
    private final Duration timeout;
    private final HttpClient client;

    public GeminiTtsProvider(String apiKey, String model, String voice, Duration timeout) {
        if (apiKey == null || apiKey.isBlank()) throw new IllegalArgumentException("Gemini API key is required");
        this.apiKey = apiKey.trim();
        this.model = model == null || model.isBlank() ? "gemini-3.8-flash-tts" : model.trim();
        this.voice = voice == null || voice.isBlank() ? "Kore" : voice.trim();
        this.timeout = timeout == null ? Duration.ofSeconds(35) : timeout;
        this.client = HttpClient.newBuilder().connectTimeout(this.timeout).build();
    }

    @Override public CompletableFuture<byte[]> synthesize(String text) {
        String input = text == null ? "" : text.trim();
        if (input.isEmpty() || input.length() > 500)
            return CompletableFuture.failedFuture(new IllegalArgumentException("TTS chunk length is invalid"));
        return CompletableFuture.supplyAsync(() -> synthesizeBlocking(input));
    }

    private byte[] synthesizeBlocking(String text) {
        try {
            JsonObject part = new JsonObject();
            part.addProperty("text", text);
            JsonArray parts = new JsonArray(); parts.add(part);
            JsonObject content = new JsonObject(); content.add("parts", parts);
            JsonArray contents = new JsonArray(); contents.add(content);

            JsonObject prebuilt = new JsonObject(); prebuilt.addProperty("voiceName", voice);
            JsonObject voiceConfig = new JsonObject(); voiceConfig.add("prebuiltVoiceConfig", prebuilt);
            JsonObject speechConfig = new JsonObject(); speechConfig.add("voiceConfig", voiceConfig);
            JsonArray modalities = new JsonArray(); modalities.add("AUDIO");
            JsonObject generation = new JsonObject();
            generation.add("responseModalities", modalities);
            generation.add("speechConfig", speechConfig);
            JsonObject body = new JsonObject();
            body.add("contents", contents);
            body.add("generationConfig", generation);

            URI endpoint = URI.create("https://generativelanguage.googleapis.com/v1beta/models/"
                    + model + ":generateContent");
            HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new IllegalStateException("Gemini TTS returned HTTP " + response.statusCode());
            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            JsonArray candidates = root.getAsJsonArray("candidates");
            if (candidates == null || candidates.isEmpty()) throw new IllegalStateException("Gemini returned no audio candidate");
            JsonArray outputParts = candidates.get(0).getAsJsonObject()
                    .getAsJsonObject("content").getAsJsonArray("parts");
            for (JsonElement element : outputParts) {
                JsonObject outputPart = element.getAsJsonObject();
                if (!outputPart.has("inlineData")) continue;
                JsonObject inline = outputPart.getAsJsonObject("inlineData");
                if (!inline.has("data")) continue;
                byte[] audio = Base64.getDecoder().decode(inline.get("data").getAsString());
                String mime = inline.has("mimeType") ? inline.get("mimeType").getAsString() : "audio/wav";
                byte[] wav = mime.toLowerCase().contains("wav") ? audio : pcmToWav(audio, 24000);
                if (wav.length < 44 || wav.length > 262144)
                    throw new IllegalStateException("Gemini TTS audio exceeds the current voice packet limit");
                if (wav[0] != 'R' || wav[1] != 'I' || wav[2] != 'F' || wav[3] != 'F'
                        || wav[8] != 'W' || wav[9] != 'A' || wav[10] != 'V' || wav[11] != 'E')
                    throw new IllegalStateException("Gemini TTS returned an unsupported audio container");
                return wav;
            }
            throw new IllegalStateException("Gemini returned no inline audio data");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Gemini TTS interrupted", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Gemini TTS failed: " + exception.getClass().getSimpleName(), exception);
        }
    }

    private static byte[] pcmToWav(byte[] pcm, int sampleRate) {
        if (pcm.length == 0 || pcm.length % 2 != 0) throw new IllegalArgumentException("Invalid PCM audio");
        ByteBuffer out = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        out.put(new byte[]{'R','I','F','F'}).putInt(36 + pcm.length);
        out.put(new byte[]{'W','A','V','E','f','m','t',' '}).putInt(16);
        out.putShort((short)1).putShort((short)1).putInt(sampleRate);
        out.putInt(sampleRate * 2).putShort((short)2).putShort((short)16);
        out.put(new byte[]{'d','a','t','a'}).putInt(pcm.length).put(pcm);
        return out.array();
    }
}
