package foreverlive.modid.llm;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Orchestrates asynchronous inference and safe fallback without blocking game ticks.
 * Provider output is never promoted to the fallback bank automatically: generated text
 * may contain fabricated world facts and is not a trustworthy cache entry.
 */
public final class LlmGateway {
    private final java.util.List<OpenAiCompatibleProvider> providers;
    private final FallbackBank fallbackBank;
    private final Function<LlmTurn, String> fallbackCategory;

    public LlmGateway(OpenAiCompatibleProvider provider, FallbackBank fallbackBank,
                      Function<LlmTurn, String> fallbackCategory) {
        this(java.util.List.of(provider), fallbackBank, fallbackCategory);
    }

    public LlmGateway(java.util.List<OpenAiCompatibleProvider> providers, FallbackBank fallbackBank,
                      Function<LlmTurn, String> fallbackCategory) {
        this.providers = providers == null ? java.util.List.of() : java.util.List.copyOf(providers);
        if (this.providers.isEmpty()) throw new IllegalArgumentException("At least one LLM provider is required");
        this.fallbackBank = fallbackBank;
        this.fallbackCategory = fallbackCategory == null ? ignored -> "general" : fallbackCategory;
    }

    public CompletableFuture<LlmReply> respond(LlmTurn turn) {
        return completeWithFallback(0, turn, null).exceptionally(error -> {
            String category = fallbackCategory.apply(turn);
            String speech = fallbackBank.find(category).orElse(
                    "Сейчас я не могу связаться со своими мыслями. Попробуй ещё раз немного позже.");
            return new LlmReply(speech, "LLM unavailable: " + rootMessage(error),
                    java.util.List.of(), true, "fallback-bank");
        });
    }

    public CompletableFuture<LlmReply> stream(LlmTurn turn, java.util.function.Consumer<String> sentenceConsumer) {
        java.util.concurrent.atomic.AtomicBoolean emitted = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.function.Consumer<String> tracked = sentence -> { emitted.set(true); sentenceConsumer.accept(sentence); };
        return streamWithFallback(0, turn, tracked, emitted, null).exceptionally(error -> {
            if (emitted.get()) return new LlmReply("", "LLM provider failed after partial output",
                    java.util.List.of(), true, "partial-stream");
            String category = fallbackCategory.apply(turn);
            String speech = fallbackBank.find(category).orElse(
                    "Сейчас я не могу связаться со своими мыслями. Попробуй ещё раз немного позже.");
            sentenceConsumer.accept(speech);
            return new LlmReply(speech, "LLM stream unavailable: " + rootMessage(error),
                    java.util.List.of(), true, "fallback-bank");
        });
    }

    private java.util.concurrent.CompletableFuture<LlmReply> completeWithFallback(
            int index, LlmTurn turn, Throwable previous) {
        if (index >= providers.size()) return java.util.concurrent.CompletableFuture.failedFuture(
                previous == null ? new IllegalStateException("No LLM provider available") : previous);
        return providers.get(index).complete(turn).handle((reply, error) -> {
            if (error == null && reply != null) return java.util.concurrent.CompletableFuture.completedFuture(reply);
            Throwable cause = error == null ? new IllegalStateException("Empty LLM response")
                    : (error.getCause() == null ? error : error.getCause());
            return completeWithFallback(index + 1, turn, cause);
        }).thenCompose(future -> future);
    }

    private java.util.concurrent.CompletableFuture<LlmReply> streamWithFallback(
            int index, LlmTurn turn, java.util.function.Consumer<String> consumer,
            java.util.concurrent.atomic.AtomicBoolean emitted, Throwable previous) {
        if (index >= providers.size()) return java.util.concurrent.CompletableFuture.failedFuture(
                previous == null ? new IllegalStateException("No LLM provider available") : previous);
        return providers.get(index).stream(turn, consumer).handle((reply, error) -> {
            if (error == null && reply != null) return java.util.concurrent.CompletableFuture.completedFuture(reply);
            if (emitted.get()) return java.util.concurrent.CompletableFuture.<LlmReply>failedFuture(
                    error == null ? new IllegalStateException("LLM stream failed after output")
                            : (error.getCause() == null ? error : error.getCause()));
            Throwable cause = error == null ? new IllegalStateException("Empty LLM stream")
                    : (error.getCause() == null ? error : error.getCause());
            return streamWithFallback(index + 1, turn, consumer, emitted, cause);
        }).thenCompose(future -> future);
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName()
                : message.substring(0, Math.min(180, message.length()));
    }
}
