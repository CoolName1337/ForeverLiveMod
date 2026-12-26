package foreverlive.modid.voice;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** OpenAI-compatible multipart audio/transcriptions adapter (e.g. Whisper API). */
public final class OpenAiCompatibleSttProvider implements SttProvider {
    private final URI endpoint;
    private final String model;
    private final String apiKey;
    private final HttpClient client;
    private final Duration timeout;

    public OpenAiCompatibleSttProvider(URI endpoint, String model, String apiKey, Duration timeout) {
        if (endpoint == null || model == null || model.isBlank())
            throw new IllegalArgumentException("STT endpoint and model are required");
        this.endpoint = endpoint;
        this.model = model;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.timeout = timeout == null ? Duration.ofSeconds(20) : timeout;
        if (this.timeout.isZero() || this.timeout.isNegative())
            throw new IllegalArgumentException("Invalid STT timeout");
        this.client = HttpClient.newBuilder().connectTimeout(this.timeout).build();
    }

    @Override
    public CompletableFuture<String> transcribe(byte[] wavAudio) {
        if (wavAudio == null || wavAudio.length < 44 || wavAudio.length > 262144)
            return CompletableFuture.failedFuture(new IllegalArgumentException("Audio payload size is invalid"));
        return CompletableFuture.supplyAsync(() -> {
            try {
                String boundary = "ForeverLive-" + UUID.randomUUID();
                byte[] body = multipart(boundary, wavAudio);
                HttpRequest.Builder request = HttpRequest.newBuilder(endpoint)
                        .timeout(timeout)
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .header("Accept", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body));
                if (!apiKey.isBlank()) request.header("Authorization", "Bearer " + apiKey);
                HttpResponse<String> response = client.send(request.build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() < 200 || response.statusCode() >= 300)
                    throw new IllegalStateException("STT provider returned HTTP " + response.statusCode());
                if (response.body() == null || response.body().length() > 8192)
                    throw new IllegalStateException("STT response is empty or too large");
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                String text = json.has("text") && json.get("text").isJsonPrimitive()
                        ? json.get("text").getAsString().trim() : "";
                if (text.isBlank()) throw new IllegalStateException("STT provider returned an empty transcript");
                if (text.length() > 1800) text = text.substring(0, 1800);
                return text;
            } catch (IOException exception) {
                throw new IllegalStateException("STT request failed: " + exception.getClass().getSimpleName(), exception);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("STT request interrupted", exception);
            }
        });
    }

    private byte[] multipart(String boundary, byte[] audio) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(audio.length + 512);
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n"
                + model + "\r\n");
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"response_format\"\r\n\r\njson\r\n");
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n"
                + "Content-Type: audio/wav\r\n\r\n");
        out.write(audio);
        write(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String value) throws IOException {
        out.write(value.getBytes(StandardCharsets.UTF_8));
    }
}
