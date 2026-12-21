package foreverlive.modid.voice;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Ordered provider failover. Providers are tried one at a time; no duplicate audio uploads. */
public final class FallbackSttProvider implements SttProvider {
    private final List<SttProvider> providers;
    public FallbackSttProvider(List<SttProvider> providers) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
        if (this.providers.isEmpty()) throw new IllegalArgumentException("At least one STT provider is required");
    }
    @Override public CompletableFuture<String> transcribe(byte[] audio) {
        return attempt(0, audio, null);
    }
    private CompletableFuture<String> attempt(int index, byte[] audio, Throwable previous) {
        if (index >= providers.size())
            return CompletableFuture.failedFuture(previous == null
                    ? new IllegalStateException("No STT provider available") : previous);
        CompletableFuture<String> result;
        try { result = providers.get(index).transcribe(audio); }
        catch (Throwable error) { return attempt(index + 1, audio, error); }
        return result.handle((value, error) -> {
            if (error == null && value != null && !value.isBlank()) return CompletableFuture.completedFuture(value);
            Throwable cause = error == null ? new IllegalStateException("Provider returned empty transcript")
                    : (error.getCause() == null ? error : error.getCause());
            return attempt(index + 1, audio, cause);
        }).thenCompose(future -> future);
    }
}
