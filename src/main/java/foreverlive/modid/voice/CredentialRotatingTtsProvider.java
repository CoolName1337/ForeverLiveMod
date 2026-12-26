package foreverlive.modid.voice;

import foreverlive.modid.llm.CredentialPool;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Rebuilds a TTS adapter with the next credential after an authentication/throttle/transient failure. */
public final class CredentialRotatingTtsProvider implements TtsProvider {
    private final CredentialPool credentials;
    private final Function<String, TtsProvider> factory;
    public CredentialRotatingTtsProvider(List<String> keys, Function<String, TtsProvider> factory) {
        this.credentials = new CredentialPool(keys);
        this.factory = factory;
    }
    @Override public CompletableFuture<byte[]> synthesize(String text) {
        return attempt(text, 0, null);
    }
    private CompletableFuture<byte[]> attempt(String text, int attempts, Throwable previous) {
        if (attempts > credentials.size() || (credentials.size() == 0 && attempts > 0))
            return CompletableFuture.failedFuture(previous == null ? new IllegalStateException("No TTS credential available") : previous);
        String key = credentials.acquire();
        if (credentials.size() > 0 && key.isBlank())
            return CompletableFuture.failedFuture(previous == null
                    ? new IllegalStateException("All TTS credentials are cooling down") : previous);
        CompletableFuture<byte[]> call;
        try { call = factory.apply(key).synthesize(text); }
        catch (Throwable error) { return retry(text, key, attempts, error); }
        return call.handle((value, error) -> {
            if (error == null && value != null && value.length >= 44) {
                credentials.markHealthy(key);
                return CompletableFuture.completedFuture(value);
            }
            Throwable cause = error == null ? new IllegalStateException("TTS returned empty audio")
                    : (error.getCause() == null ? error : error.getCause());
            return retry(text, key, attempts, cause);
        }).thenCompose(future -> future);
    }
    private CompletableFuture<byte[]> retry(String text, String key, int attempts, Throwable error) {
        if (!key.isBlank()) credentials.coolDown(key, cooldown(error));
        return attempt(text, attempts + 1, error);
    }
    private static Duration cooldown(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null) root = root.getCause();
        String message = String.valueOf(root.getMessage());
        if (message.contains("429")) return Duration.ofSeconds(60);
        if (message.contains("401") || message.contains("403")) return Duration.ofMinutes(10);
        return Duration.ofSeconds(8);
    }
}
