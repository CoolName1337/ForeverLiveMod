package foreverlive.modid.voice;

import com.google.gson.*;
import foreverlive.modid.llm.*;
import java.net.URI;
import java.time.Duration;
import java.util.*;

/**
 * Builds independent LLM/STT/TTS provider chains from providers + pipeline config.
 * Pipeline arrays are ordered failover priorities, never fan-out lists.
 */
public final class VoiceProviderRegistry {
    public record Runtime(LlmGateway llm, SttProvider stt, TtsProvider tts) {}
    private VoiceProviderRegistry() {}

    public static Runtime load(JsonObject root) {
        boolean enabled = !root.has("enabled") || root.get("enabled").getAsBoolean();
        if (!enabled) return new Runtime(null, null, null);
        JsonObject providerRoot = object(root, "providers");
        JsonObject pipeline = object(root, "pipeline");
        JsonObject credentials = object(root, "credentials");
        boolean modern = !providerRoot.isEmpty();

        Map<String, JsonObject> llmProfiles = profiles(providerRoot, "llm");
        Map<String, JsonObject> sttProfiles = profiles(providerRoot, "stt");
        Map<String, JsonObject> ttsProfiles = profiles(providerRoot, "tts");

        if (!modern) {
            llmProfiles.put("legacy", legacyProfile(root, "llm"));
            sttProfiles.put("legacy", legacyProfile(root, "stt"));
            ttsProfiles.put("legacy", legacyProfile(root, "tts"));
            String shared = string(root, "googleApiKey", "");
            for (JsonObject profile : List.of(llmProfiles.get("legacy"), sttProfiles.get("legacy"), ttsProfiles.get("legacy"))) {
                if (string(profile, "apiKey", "").isBlank() && !shared.isBlank()) profile.addProperty("apiKey", shared);
            }
        }

        List<OpenAiCompatibleProvider> llmProviders = new ArrayList<>();
        Map<String, LlmRoutingPolicy.Profile> routingProfiles = new LinkedHashMap<>();
        for (String id : chain(pipeline, "llm", llmProfiles, modern ? null : "legacy")) {
            JsonObject p = llmProfiles.get(id);
            String type = string(p, "type", string(p, "provider", "openai-compatible")).toLowerCase(Locale.ROOT);
            if (!isCompatible(type)) throw new IllegalArgumentException("Unsupported LLM provider type '" + type + "' for profile " + id);
            String endpoint = required(p, "endpoint", id);
            String model = required(p, "model", id);
            int timeout = bounded(p, "timeoutSeconds", 20, 2, 90);
            int output = bounded(p, "maxOutputTokens", 220, 32, 1024);
            List<String> providerKeys = keys(p, credentials);
            if (!string(p, "apiKeyRef", "").isBlank() && providerKeys.isEmpty()) continue;
            llmProviders.add(new OpenAiCompatibleProvider(new LlmProviderConfig(id, URI.create(endpoint), model,
                    providerKeys, Duration.ofSeconds(timeout), output, true)));
            String tier = string(p, "routingTier", inferTier(id, model, type));
            int priority = bounded(p, "routingPriority", 0, -1000, 1000);
            routingProfiles.put(id, new LlmRoutingPolicy.Profile(id, tier, priority));
        }

        List<SttProvider> sttProviders = new ArrayList<>();
        List<String> sttNames = new ArrayList<>();
        for (String id : chain(pipeline, "stt", sttProfiles, modern ? null : "legacy")) {
            JsonObject p = sttProfiles.get(id);
            String type = string(p, "type", string(p, "provider", "openai-compatible")).toLowerCase(Locale.ROOT);
            String model = string(p, "model", type.equals("gemini") ? "gemini-3.8-flash" : "gpt-transcribe");
            Duration timeout = Duration.ofSeconds(bounded(p, "timeoutSeconds", 20, 2, 90));
            List<String> providerKeys = keys(p, credentials);
            if (!string(p, "apiKeyRef", "").isBlank() && providerKeys.isEmpty()) continue;
            if (type.equals("gemini") && providerKeys.isEmpty()) continue;
            if (type.equals("gemini")) {
                sttProviders.add(new CredentialRotatingSttProvider(providerKeys,
                        key -> new GeminiSttProvider(key, model, timeout)));
                sttNames.add(id);
            } else if (isCompatible(type) || type.equals("whisper") || type.equals("groq-whisper")) {
                URI endpoint = URI.create(required(p, "endpoint", id));
                sttProviders.add(new CredentialRotatingSttProvider(providerKeys,
                        key -> new OpenAiCompatibleSttProvider(endpoint, model, key, timeout)));
                sttNames.add(id);
            } else throw new IllegalArgumentException("Unsupported STT provider type '" + type + "' for profile " + id);
        }

        List<TtsProvider> ttsProviders = new ArrayList<>();
        List<String> ttsNames = new ArrayList<>();
        for (String id : chain(pipeline, "tts", ttsProfiles, modern ? null : "legacy")) {
            JsonObject p = ttsProfiles.get(id);
            String type = string(p, "type", string(p, "provider", "openai-compatible")).toLowerCase(Locale.ROOT);
            String voice = string(p, "voice", type.equals("edge") ? "ru-RU-DmitryNeural" : "alloy");
            Duration timeout = Duration.ofSeconds(bounded(p, "timeoutSeconds", 35, 2, 120));
            String model = string(p, "model", "tts-1");
            List<String> providerKeys = keys(p, credentials);
            if (!string(p, "apiKeyRef", "").isBlank() && providerKeys.isEmpty()) continue;
            if (type.equals("elevenlabs")) {
                String voiceId = string(p, "voice", "");
                if (providerKeys.isEmpty() || voiceId.isBlank() || voiceId.startsWith("YOUR_")) continue;
                String elevenModel = string(p, "model", "eleven_flash_v2_5");
                ttsProviders.add(new CredentialRotatingTtsProvider(providerKeys,
                        key -> new ElevenLabsTtsProvider(key, voiceId, elevenModel, timeout)));
                ttsNames.add(id);
            } else if (type.equals("edge") || type.equals("edge-tts")) {
                ttsProviders.add(new EdgeTtsProvider(voice, timeout));
                ttsNames.add(id);
            } else if (type.equals("gemini")) {
                if (providerKeys.isEmpty()) continue;
                String geminiModel = string(p, "model", "gemini-3.8-flash-tts");
                ttsProviders.add(new CredentialRotatingTtsProvider(providerKeys,
                        key -> new GeminiTtsProvider(key, geminiModel, voice, timeout)));
                ttsNames.add(id);
            } else if (isCompatible(type)) {
                URI endpoint = URI.create(required(p, "endpoint", id));
                ttsProviders.add(new CredentialRotatingTtsProvider(providerKeys,
                        key -> new OpenAiCompatibleTtsProvider(endpoint, model, voice, key, timeout)));
                ttsNames.add(id);
            } else throw new IllegalArgumentException("Unsupported TTS provider type '" + type + "' for profile " + id);
        }

        LlmGateway llm = llmProviders.isEmpty() ? null : new LlmGateway(llmProviders, new FallbackBank(), turn -> "general", new LlmRoutingPolicy(routingProfiles));
        SttProvider stt = sttProviders.isEmpty() ? null
                : new FallbackSttProvider(sttProviders, sttNames);
        TtsProvider tts = ttsProviders.isEmpty() ? null
                : new FallbackTtsProvider(ttsProviders, ttsNames);
        return new Runtime(llm, stt, tts);
    }

    private static Map<String, JsonObject> profiles(JsonObject providers, String stage) {
        Map<String, JsonObject> result = new LinkedHashMap<>();
        JsonObject group = object(providers, stage);
        for (Map.Entry<String, JsonElement> entry : group.entrySet()) {
            if (entry.getValue().isJsonObject()) result.put(entry.getKey(), entry.getValue().getAsJsonObject());
        }
        return result;
    }

    private static JsonObject legacyProfile(JsonObject root, String stage) {
        JsonObject original = object(root, stage);
        JsonObject copy = original.deepCopy();
        copy.addProperty("type", string(original, "provider", "openai-compatible"));
        return copy;
    }

    private static List<String> chain(JsonObject pipeline, String stage, Map<String, JsonObject> profiles, String legacy) {
        List<String> result = new ArrayList<>();
        JsonElement configured = pipeline.get(stage);
        if (configured != null && configured.isJsonArray()) {
            for (JsonElement item : configured.getAsJsonArray()) {
                if (!item.isJsonPrimitive()) continue;
                String id = item.getAsString().trim();
                if (!id.isBlank() && profiles.containsKey(id) && !result.contains(id)) result.add(id);
            }
            if (result.size() != configured.getAsJsonArray().size())
                throw new IllegalArgumentException("Pipeline '" + stage + "' references an unknown or invalid provider profile");
        } else if (configured != null && configured.isJsonPrimitive()) {
            String id = configured.getAsString().trim();
            if (profiles.containsKey(id)) result.add(id);
            else throw new IllegalArgumentException("Pipeline '" + stage + "' references unknown profile '" + id + "'");
        } else if (legacy != null && profiles.containsKey(legacy)) result.add(legacy);
        if (result.isEmpty() && !profiles.isEmpty())
            throw new IllegalArgumentException("Pipeline '" + stage + "' must contain at least one provider profile");
        return result;
    }

    private static List<String> keys(JsonObject profile, JsonObject credentials) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        add(result, string(profile, "apiKey", ""));
        JsonElement many = profile.get("apiKeys");
        if (many != null && many.isJsonArray()) for (JsonElement item : many.getAsJsonArray())
            if (item.isJsonPrimitive()) add(result, item.getAsString());
        addEnv(result, string(profile, "apiKeyEnv", ""));
        JsonElement envs = profile.get("apiKeyEnvs");
        if (envs != null && envs.isJsonArray()) for (JsonElement item : envs.getAsJsonArray())
            if (item.isJsonPrimitive()) addEnv(result, item.getAsString());
        String ref = string(profile, "apiKeyRef", "");
        if (!ref.isBlank()) addCredential(result, string(credentials, ref, ""));
        return List.copyOf(result);
    }

    /**
     * Credential values in providers.json are literal API keys by default.
     * Environment variables remain available explicitly via "env:VARIABLE_NAME".
     * For backward compatibility, a bare value that names an existing environment
     * variable is still resolved as an environment-variable reference.
     */
    private static void addCredential(Set<String> out, String value) {
        if (value == null || value.isBlank()) return;
        String credential = value.trim();
        if (credential.regionMatches(true, 0, "env:", 0, 4)) {
            add(out, System.getenv(credential.substring(4).trim()));
            return;
        }
        String legacyEnvironmentValue = System.getenv(credential);
        if (legacyEnvironmentValue != null && !legacyEnvironmentValue.isBlank()) {
            add(out, legacyEnvironmentValue);
            return;
        }
        add(out, credential);
    }

    private static void addEnv(Set<String> out, String name) {
        if (!name.isBlank()) add(out, System.getenv(name));
    }
    private static void add(Set<String> out, String value) {
        if (value != null && !value.isBlank()) out.add(value.trim());
    }
    private static String first(List<String> values) { return values.isEmpty() ? "" : values.get(0); }
    private static String inferTier(String id, String model, String type) {
        String hint = (id + " " + model + " " + type).toLowerCase(Locale.ROOT);
        if (hint.contains("local") || hint.contains("flash-lite") || hint.contains("flash_lite")
                || hint.contains("mini") || hint.contains("economy") || hint.contains("free")) return "economy";
        if (hint.contains("gpt-5") || hint.contains("gpt-6") || hint.contains("opus")
                || hint.contains("pro") || hint.contains("premium") || hint.contains("reasoner")) return "premium";
        return "balanced";
    }
    private static boolean isCompatible(String type) {
        return type.equals("openai-compatible") || type.equals("openai") || type.equals("gemini") || type.equals("groq")
                || type.equals("local") || type.equals("ollama") || type.equals("lm-studio");
    }
    private static String required(JsonObject p, String key, String id) {
        String value = string(p, key, "");
        if (value.isBlank()) throw new IllegalArgumentException("Provider profile '" + id + "' requires '" + key + "'");
        return value;
    }
    private static int bounded(JsonObject p, String key, int fallback, int min, int max) {
        try { return p.has(key) ? Math.max(min, Math.min(max, p.get(key).getAsInt())) : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }
    private static String string(JsonObject p, String key, String fallback) {
        return p != null && p.has(key) && p.get(key).isJsonPrimitive() ? p.get(key).getAsString() : fallback;
    }
    private static JsonObject object(JsonObject p, String key) {
        return p != null && p.has(key) && p.get(key).isJsonObject() ? p.getAsJsonObject(key) : new JsonObject();
    }
}
