package foreverlive.modid.llm;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** Async OpenAI-compatible provider adapter. Supports Grok, Ollama and compatible gateways. */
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
        String key = keys.acquire();
        if (!config.apiKeys().isEmpty() && key.isEmpty())
            return CompletableFuture.failedFuture(new IllegalStateException("All provider keys are cooling down"));
        JsonObject root = new JsonObject();
        root.addProperty("model", config.model());
        root.addProperty("max_tokens", config.maxOutputTokens());
        root.addProperty("stream", false);
        JsonArray messages = new JsonArray();
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content", "You are an NPC in a persistent Minecraft world. Use only the supplied facts. "
                + "Return one JSON object with keys speech (string), developer_insight (string), operations (array). "
                + "Each operation has type, target and payload strings. Allowed operation types are WALK_TO, "
                + "OFFER_QUEST, ACCEPT_QUEST, CHANGE_RELATIONSHIP, SET_BEHAVIOR, NONE. Never claim an operation "
                + "was executed. Do not invent memories, locations or relationships. Context: " + turn.compactContext());
        messages.add(system);
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", turn.userText());
        messages.add(user);
        root.add("messages", messages);
        root.add("response_format", new JsonObject());
        root.getAsJsonObject("response_format").addProperty("type", "json_object");

        HttpRequest.Builder builder = HttpRequest.newBuilder(config.endpoint())
                .timeout(config.timeout()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(root.toString()));
        if (!key.isEmpty()) builder.header("Authorization", "Bearer " + key);
        return client.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() == 429 || response.statusCode() == 401 || response.statusCode() >= 500) {
                        if (!key.isEmpty()) keys.coolDown(key, Duration.ofSeconds(response.statusCode() == 429 ? 30 : 8));
                    }
                    if (response.statusCode() < 200 || response.statusCode() >= 300)
                        throw new IllegalStateException("LLM provider returned HTTP " + response.statusCode());
                    if (!key.isEmpty()) keys.markHealthy(key);
                    JsonObject envelope = JsonParser.parseString(response.body()).getAsJsonObject();
                    String content = envelope.getAsJsonArray("choices").get(0).getAsJsonObject()
                            .getAsJsonObject("message").get("content").getAsString();
                    JsonObject answer = JsonParser.parseString(content).getAsJsonObject();
                    java.util.ArrayList<LlmReply.ProposedOperation> operations = new java.util.ArrayList<>();
                    if (answer.has("operations") && answer.get("operations").isJsonArray()) {
                        for (JsonElement item : answer.getAsJsonArray("operations")) {
                            if (!item.isJsonObject()) continue;
                            JsonObject op = item.getAsJsonObject();
                            operations.add(new LlmReply.ProposedOperation(str(op, "type"), str(op, "target"), str(op, "payload")));
                        }
                    }
                    return new LlmReply(str(answer, "speech"), str(answer, "developer_insight"), operations, false, config.id());
                });
    }
    private static String str(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
    }
}
