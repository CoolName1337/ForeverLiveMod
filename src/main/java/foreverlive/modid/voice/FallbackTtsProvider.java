package foreverlive.modid.voice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Ordered TTS failover with per-provider latency and root-cause diagnostics. */
public final class FallbackTtsProvider implements TtsProvider {
    private static final Logger LOGGER = LoggerFactory.getLogger("forever_live/voice");
    private final List<TtsProvider> providers;
    private final List<String> names;

    public FallbackTtsProvider(List<TtsProvider> providers) {
        this(providers, List.of());
    }

    public FallbackTtsProvider(List<TtsProvider> providers, List<String> names) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
        this.names = names == null ? List.of() : List.copyOf(names);
        if (this.providers.isEmpty()) throw new IllegalArgumentException("At least one TTS provider is required");
    }

    @Override public CompletableFuture<byte[]> synthesize(String text) {
        return attempt(0, text, null);
    }

    private CompletableFuture<byte[]> attempt(int index, String text, Throwable previous) {
        if (index >= providers.size()) return CompletableFuture.failedFuture(previous == null
                ? new IllegalStateException("No TTS provider available") : previous);
        String name = index < names.size() ? names.get(index) : "tts-" + (index + 1);
        long started = System.nanoTime();
        LOGGER.info("[VOICE][TTS] provider={} status=started chars={}", name, text == null ? 0 : text.length());
        CompletableFuture<byte[]> request;
        try {
            request = providers.get(index).synthesize(text);
        } catch (Throwable error) {
            logFailure(name, started, error);
            return attempt(index + 1, text, error);
        }
        return request.handle((value, error) -> {
            if (error == null && value != null && value.length >= 44) {
                LOGGER.info("[VOICE][TTS] provider={} status=ok latencyMs={} audioBytes={}",
                        name, elapsedMs(started), value.length);
                return CompletableFuture.completedFuture(value);
            }
            Throwable cause = root(error == null
                    ? new IllegalStateException("Provider returned empty audio") : error);
            logFailure(name, started, cause);
            return attempt(index + 1, text, cause);
        }).thenCompose(future -> future);
    }

    private static void logFailure(String name, long started, Throwable error) {
        Throwable cause = root(error);
        LOGGER.warn("[VOICE][TTS] provider={} status=failed latencyMs={} cause={} message={}",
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
