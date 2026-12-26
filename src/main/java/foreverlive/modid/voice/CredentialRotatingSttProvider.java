package foreverlive.modid.voice;

import foreverlive.modid.llm.CredentialPool;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Rebuilds an STT adapter with the next credential after an authentication/throttle/transient failure. */
public final class CredentialRotatingSttProvider implements SttProvider {
    private final CredentialPool credentials;
    private final Function<String, SttProvider> factory;
    public CredentialRotatingSttProvider(List<String> keys, Function<String, SttProvider> factory) {
        this.credentials = new CredentialPool(keys);
        this.factory = factory;
    }
    @Override public CompletableFuture<String> transcribe(byte[] audio) {
        return attempt(audio, null, 0, null);
    }
    private CompletableFuture<String> attempt(byte[] audio, String previousKey, int attempts, Throwable previous) {
        if (attempts > credentials.size() || (credentials.size() == 0 && attempts > 0))
            return CompletableFuture.failedFuture(previous == null ? new IllegalStateException("No STT credential available") : previous);
        String key = credentials.acquire();
        if (credentials.size() > 0 && key.isBlank())
            return CompletableFuture.failedFuture(previous == null
                    ? new IllegalStateException("All STT credentials are cooling down") : previous);
        CompletableFuture<String> call;
        try { call = factory.apply(key).transcribe(audio); }
        catch (Throwable error) { return retry(audio, key, attempts, error); }
        return call.handle((value, error) -> {
            if (error == null && value != null && !value.isBlank()) {
                credentials.markHealthy(key);
                return CompletableFuture.completedFuture(value);
            }
            Throwable cause = error == null ? new IllegalStateException("STT returned an empty transcript")
                    : (error.getCause() == null ? error : error.getCause());
            return retry(audio, key, attempts, cause);
        }).thenCompose(future -> future);
    }
    private CompletableFuture<String> retry(byte[] audio, String key, int attempts, Throwable error) {
        if (!key.isBlank()) credentials.coolDown(key, cooldown(error));
        return attempt(audio, key, attempts + 1, error);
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
