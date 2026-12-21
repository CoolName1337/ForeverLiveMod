package foreverlive.modid.voice;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;

/** Gemini audio-understanding transcription adapter using inline WAV data. */
public final class GeminiSttProvider implements SttProvider {
    private final String apiKey;
    private final String model;
    private final Duration timeout;
    private final HttpClient client;

    public GeminiSttProvider(String apiKey, String model, Duration timeout) {
        if (apiKey == null || apiKey.isBlank()) throw new IllegalArgumentException("Gemini API key is required");
        this.apiKey = apiKey.trim();
        this.model = model == null || model.isBlank() ? "gemini-3.8-flash" : model.trim();
        this.timeout = timeout == null ? Duration.ofSeconds(30) : timeout;
        this.client = HttpClient.newBuilder().connectTimeout(this.timeout).build();
    }

    @Override public CompletableFuture<String> transcribe(byte[] wavAudio) {
        if (wavAudio == null || wavAudio.length < 44 || wavAudio.length > 262144)
            return CompletableFuture.failedFuture(new IllegalArgumentException("Audio payload size is invalid"));
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject partText = new JsonObject();
                partText.addProperty("text", "Transcribe the speech in this audio accurately. Return only the spoken words, without commentary. Preserve the original language.");
                JsonObject inline = new JsonObject();
                inline.addProperty("mime_type", "audio/wav");
                inline.addProperty("data", Base64.getEncoder().encodeToString(wavAudio));
                JsonObject partAudio = new JsonObject();
                partAudio.add("inline_data", inline);
                JsonArray parts = new JsonArray();
                parts.add(partText);
                parts.add(partAudio);
                JsonObject content = new JsonObject();
                content.add("parts", parts);
                JsonArray contents = new JsonArray();
                contents.add(content);
                JsonObject body = new JsonObject();
                body.add("contents", contents);
                URI endpoint = URI.create("https://generativelanguage.googleapis.com/v1beta/models/"
                        + model + ":generateContent?key=" + apiKey);
                HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(timeout)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() < 200 || response.statusCode() >= 300)
                    throw new IllegalStateException("Gemini STT returned HTTP " + response.statusCode());
                JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
                JsonArray candidates = root.getAsJsonArray("candidates");
                if (candidates == null || candidates.isEmpty()) throw new IllegalStateException("Gemini returned no transcription");
                JsonArray responseParts = candidates.get(0).getAsJsonObject().getAsJsonObject("content").getAsJsonArray("parts");
                StringBuilder transcript = new StringBuilder();
                for (JsonElement element : responseParts) {
                    JsonObject part = element.getAsJsonObject();
                    if (part.has("text") && part.get("text").isJsonPrimitive())
                        transcript.append(part.get("text").getAsString());
                }
                String text = transcript.toString().trim();
                if (text.isBlank()) throw new IllegalStateException("Gemini returned an empty transcript");
                return text.length() > 1800 ? text.substring(0, 1800) : text;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Gemini STT interrupted", exception);
            } catch (Exception exception) {
                throw new IllegalStateException("Gemini STT failed: " + exception.getClass().getSimpleName(), exception);
            }
        });
    }
}
