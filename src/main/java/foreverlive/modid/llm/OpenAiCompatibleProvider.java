package foreverlive.modid.llm;

import com.google.gson.*;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;

/** OpenAI-compatible adapter. Supports ordinary completion and SSE delta streaming. */
public final class OpenAiCompatibleProvider {
    private final LlmProviderConfig config;
    private final ProviderKeyRotator keys;
    private final HttpClient client;

    public OpenAiCompatibleProvider(LlmProviderConfig config) {
        this.config = config;
        this.keys = new ProviderKeyRotator(config.apiKeys());
        this.client = HttpClient.newBuilder().connectTimeout(config.timeout()).build();
    }

    public CompletableFuture<LlmReply> complete(LlmTurn turn) {
        if (!config.enabled()) return CompletableFuture.failedFuture(new IllegalStateException("Provider disabled"));
        String key = acquireKey();
        if (key == null) return CompletableFuture.failedFuture(new IllegalStateException("All provider keys are cooling down"));
        HttpRequest request = request(turn, key, false);
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(response -> {
                    checkStatus(response.statusCode(), key);
                    JsonObject envelope = JsonParser.parseString(response.body()).getAsJsonObject();
                    String content = envelope.getAsJsonArray("choices").get(0).getAsJsonObject()
                            .getAsJsonObject("message").get("content").getAsString();
                    return parseReply(content);
                });
    }

    /**
     * Streams SSE content deltas. The model still returns one structured JSON object;
     * completed sentence boundaries inside its speech field are emitted as soon as safe.
     */
    public CompletableFuture<LlmReply> stream(LlmTurn turn, Consumer<String> sentenceConsumer) {
        if (!config.enabled()) return CompletableFuture.failedFuture(new IllegalStateException("Provider disabled"));
        String key = acquireKey();
        if (key == null) return CompletableFuture.failedFuture(new IllegalStateException("All provider keys are cooling down"));
        HttpRequest request = request(turn, key, true);
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).thenApplyAsync(response -> {
            checkStatus(response.statusCode(), key);
            StringBuilder json = new StringBuilder();
            StringBuilder pending = new StringBuilder();
            int emitted = 0;
            try (InputStream input = response.body();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.isEmpty() || data.equals("[DONE]")) continue;
                    JsonObject event = JsonParser.parseString(data).getAsJsonObject();
                    JsonArray choices = event.getAsJsonArray("choices");
                    if (choices == null || choices.isEmpty()) continue;
                    JsonObject delta = choices.get(0).getAsJsonObject().getAsJsonObject("delta");
                    if (delta == null || !delta.has("content") || !delta.get("content").isJsonPrimitive()) continue;
                    json.append(delta.get("content").getAsString());
                    String speech = partialSpeech(json.toString());
                    if (speech.length() > emitted) {
                        pending.append(speech.substring(emitted));
                        emitted = speech.length();
                        emitCompleteSentences(pending, sentenceConsumer);
                    }
                }
            } catch (Exception exception) {
                throw new IllegalStateException("LLM stream interrupted: " + exception.getClass().getSimpleName(), exception);
            }
            String speech = partialSpeech(json.toString());
            if (speech.length() > emitted) pending.append(speech.substring(emitted));
            if (!pending.toString().isBlank()) sentenceConsumer.accept(pending.toString().trim());
            return parseReply(json.toString());
        });
    }

    private String acquireKey() {
        String key = keys.acquire();
        return !config.apiKeys().isEmpty() && key.isEmpty() ? null : key;
    }

    private HttpRequest request(LlmTurn turn, String key, boolean stream) {
        JsonObject root = new JsonObject();
        root.addProperty("model", config.model());
        root.addProperty("max_tokens", config.maxOutputTokens());
        root.addProperty("stream", stream);
        JsonArray messages = new JsonArray();
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content", "You are an NPC in a persistent Minecraft world. Use only supplied facts. "
                + "Return one JSON object with keys speech (string), developer_insight (string), operations (array). "
                + "Each operation has type, target and payload strings. Allowed types: WALK_TO, OFFER_QUEST, ACCEPT_QUEST, "
                + "CHANGE_RELATIONSHIP, SET_BEHAVIOR, NONE. Never claim an operation was executed. "
                + "Do not invent memories, locations or relationships. Context: " + turn.compactContext());
        messages.add(system);
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", turn.userText());
        messages.add(user);
        root.add("messages", messages);
        root.add("response_format", new JsonObject());
        root.getAsJsonObject("response_format").addProperty("type", "json_object");
        HttpRequest.Builder builder = HttpRequest.newBuilder(config.endpoint()).timeout(config.timeout())
                .header("Content-Type", "application/json").header("Accept", stream ? "text/event-stream" : "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(root.toString()));
        if (!key.isEmpty()) builder.header("Authorization", "Bearer " + key);
        return builder.build();
    }

    private void checkStatus(int status, String key) {
        if (status == 429 || status == 401 || status >= 500) {
            if (!key.isEmpty()) keys.coolDown(key, Duration.ofSeconds(status == 429 ? 30 : 8));
        }
        if (status < 200 || status >= 300) throw new IllegalStateException("LLM provider returned HTTP " + status);
        if (!key.isEmpty()) keys.markHealthy(key);
    }

    private static void emitCompleteSentences(StringBuilder pending, Consumer<String> consumer) {
        for (int i = 0; i < pending.length(); i++) {
            char ch = pending.charAt(i);
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') {
                String sentence = pending.substring(0, i + 1).trim();
                if (!sentence.isEmpty()) consumer.accept(sentence);
                pending.delete(0, i + 1);
                i = -1;
            }
        }
    }

    /** Extracts the currently available prefix of the JSON speech string, respecting escapes. */
    private static String partialSpeech(String json) {
        int key = json.indexOf("\"speech\"");
        if (key < 0) return "";
        int colon = json.indexOf(':', key + 8);
        if (colon < 0) return "";
        int quote = json.indexOf('"', colon + 1);
        if (quote < 0) return "";
        StringBuilder decoded = new StringBuilder();
        boolean escaped = false;
        for (int i = quote + 1; i < json.length(); i++) {
            char ch = json.charAt(i);
            if (escaped) {
                switch (ch) {
                    case 'n' -> decoded.append('\n');
                    case 'r' -> decoded.append('\r');
                    case 't' -> decoded.append('\t');
                    case '"', '\\', '/' -> decoded.append(ch);
                    case 'u' -> {
                        if (i + 4 < json.length()) {
                            try { decoded.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16)); i += 4; }
                            catch (NumberFormatException ignored) { decoded.append('u'); }
                        } else decoded.append('u');
                    }
                    default -> decoded.append(ch);
                }
                escaped = false;
            } else if (ch == '\\') escaped = true;
            else if (ch == '"') break;
            else decoded.append(ch);
        }
        return decoded.toString();
    }

    private static LlmReply parseReply(String content) {
        JsonObject answer = JsonParser.parseString(content).getAsJsonObject();
        ArrayList<LlmReply.ProposedOperation> operations = new ArrayList<>();
        if (answer.has("operations") && answer.get("operations").isJsonArray()) {
            for (JsonElement item : answer.getAsJsonArray("operations")) {
                if (!item.isJsonObject()) continue;
                JsonObject op = item.getAsJsonObject();
                operations.add(new LlmReply.ProposedOperation(str(op, "type"), str(op, "target"), str(op, "payload")));
            }
        }
        return new LlmReply(str(answer, "speech"), str(answer, "developer_insight"), operations, false, "openai-compatible");
    }

    private static String str(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
    }
}
