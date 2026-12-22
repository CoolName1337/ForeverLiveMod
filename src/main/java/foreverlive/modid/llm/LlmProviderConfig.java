package foreverlive.modid.llm;

import java.net.URI;
import java.time.Duration;
import java.util.List;

/** Provider-neutral configuration for OpenAI-compatible chat/completions endpoints. */
public record LlmProviderConfig(String id, URI endpoint, String model, List<String> apiKeys,
                                Duration timeout, int maxOutputTokens, boolean enabled) {
    public LlmProviderConfig {
        if (id == null || id.isBlank() || endpoint == null || model == null || model.isBlank())
            throw new IllegalArgumentException("Provider id, endpoint and model are required");
        apiKeys = apiKeys == null ? List.of() : apiKeys.stream().filter(k -> k != null && !k.isBlank()).toList();
        timeout = timeout == null ? Duration.ofSeconds(12) : timeout;
        if (timeout.isNegative() || timeout.isZero()) throw new IllegalArgumentException("Invalid timeout");
        maxOutputTokens = Math.max(32, Math.min(2048, maxOutputTokens));
    }
}
