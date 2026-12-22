package foreverlive.modid.voice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Ordered STT failover with per-provider latency and root-cause diagnostics. */
public final class FallbackSttProvider implements SttProvider {
    private static final Logger LOGGER = LoggerFactory.getLogger("forever_live/voice");
    private final List<SttProvider> providers;
    private final List<String> names;

    public FallbackSttProvider(List<SttProvider> providers) {
        this(providers, List.of());
    }

    public FallbackSttProvider(List<SttProvider> providers, List<String> names) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
        this.names = names == null ? List.of() : List.copyOf(names);
        if (this.providers.isEmpty()) throw new IllegalArgumentException("At least one STT provider is required");
    }

    @Override public CompletableFuture<String> transcribe(byte[] audio) {
        return attempt(0, audio, null);
    }

    private CompletableFuture<String> attempt(int index, byte[] audio, Throwable previous) {
        if (index >= providers.size()) return CompletableFuture.failedFuture(previous == null
                ? new IllegalStateException("No STT provider available") : previous);
        String name = index < names.size() ? names.get(index) : "stt-" + (index + 1);
        long started = System.nanoTime();
        LOGGER.info("[VOICE][STT] provider={} status=started audioBytes={}", name, audio == null ? 0 : audio.length);
        CompletableFuture<String> request;
        try {
            request = providers.get(index).transcribe(audio);
        } catch (Throwable error) {
            logFailure(name, started, error);
            return attempt(index + 1, audio, error);
        }
        return request.handle((value, error) -> {
            if (error == null && value != null && !value.isBlank()) {
                LOGGER.info("[VOICE][STT] provider={} status=ok latencyMs={} chars={}",
                        name, elapsedMs(started), value.length());
                return CompletableFuture.completedFuture(value);
            }
            Throwable cause = root(error == null
                    ? new IllegalStateException("Provider returned empty transcript") : error);
            logFailure(name, started, cause);
            return attempt(index + 1, audio, cause);
        }).thenCompose(future -> future);
    }

    private static void logFailure(String name, long started, Throwable error) {
        Throwable cause = root(error);
        LOGGER.warn("[VOICE][STT] provider={} status=failed latencyMs={} cause={} message={}",
                name, elapsedMs(started), cause.getClass().getSimpleName(), safe(cause.getMessage()));
    }
    private static long elapsedMs(long started) { return (System.nanoTime() - started) / 1_000_000L; }
    private static Throwable root(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) current = current.getCause();
        return current;
    }
    private static String safe(String message) {
        if (message == null || message.isBlank()) return "(no message)";
        String clean = message.replaceAll("[\\r\\n\\t]", " ");
        return clean.substring(0, Math.min(240, clean.length()));
    }
}
