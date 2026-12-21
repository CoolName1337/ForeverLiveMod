package foreverlive.modid.voice;

import com.google.gson.JsonObject;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** OpenAI-compatible /v1/audio/speech adapter. Requests WAV so clients can play it directly. */
public final class OpenAiCompatibleTtsProvider implements TtsProvider {
    private final URI endpoint;
    private final String model, voice, apiKey;
    private final Duration timeout;
    private final HttpClient client;

    public OpenAiCompatibleTtsProvider(URI endpoint, String model, String voice, String apiKey, Duration timeout) {
        if (endpoint == null || model == null || model.isBlank() || voice == null || voice.isBlank())
            throw new IllegalArgumentException("TTS endpoint, model and voice are required");
        this.endpoint = endpoint;
        this.model = model;
        this.voice = voice;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.timeout = timeout == null ? Duration.ofSeconds(25) : timeout;
        this.client = HttpClient.newBuilder().connectTimeout(this.timeout).build();
    }

    @Override public CompletableFuture<byte[]> synthesize(String text) {
        String input = text == null ? "" : text.trim();
        if (input.isEmpty() || input.length() > 500)
            return CompletableFuture.failedFuture(new IllegalArgumentException("TTS chunk length is invalid"));
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("model", model);
                body.addProperty("voice", voice);
                body.addProperty("input", input);
                body.addProperty("response_format", "wav");
                HttpRequest.Builder request = HttpRequest.newBuilder(endpoint).timeout(timeout)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
                if (!apiKey.isBlank()) request.header("Authorization", "Bearer " + apiKey);
                HttpResponse<byte[]> response = client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() < 200 || response.statusCode() >= 300)
                    throw new IllegalStateException("TTS provider returned HTTP " + response.statusCode());
                byte[] wav = response.body();
                if (wav == null || wav.length < 44 || wav.length > 262144)
                    throw new IllegalStateException("TTS WAV size is outside transport limits");
                if (wav[0] != 'R' || wav[1] != 'I' || wav[2] != 'F' || wav[3] != 'F'
                        || wav[8] != 'W' || wav[9] != 'A' || wav[10] != 'V' || wav[11] != 'E')
                    throw new IllegalStateException("TTS provider did not return WAV audio");
                return wav;
            } catch (Exception exception) {
                throw new IllegalStateException("TTS synthesis failed: " + exception.getClass().getSimpleName(), exception);
            }
        });
    }
}
