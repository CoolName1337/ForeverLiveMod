package foreverlive.modid.voice;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Ordered TTS failover. The next provider is used only after the previous one fails. */
public final class FallbackTtsProvider implements TtsProvider {
    private final List<TtsProvider> providers;
    public FallbackTtsProvider(List<TtsProvider> providers) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
        if (this.providers.isEmpty()) throw new IllegalArgumentException("At least one TTS provider is required");
    }
    @Override public CompletableFuture<byte[]> synthesize(String text) {
        return attempt(0, text, null);
    }
    private CompletableFuture<byte[]> attempt(int index, String text, Throwable previous) {
        if (index >= providers.size())
            return CompletableFuture.failedFuture(previous == null
                    ? new IllegalStateException("No TTS provider available") : previous);
        CompletableFuture<byte[]> result;
        try { result = providers.get(index).synthesize(text); }
        catch (Throwable error) { return attempt(index + 1, text, error); }
        return result.handle((value, error) -> {
            if (error == null && value != null && value.length >= 44) return CompletableFuture.completedFuture(value);
            Throwable cause = error == null ? new IllegalStateException("Provider returned empty audio")
                    : (error.getCause() == null ? error : error.getCause());
            return attempt(index + 1, text, cause);
        }).thenCompose(future -> future);
    }
}
