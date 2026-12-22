package foreverlive.modid.llm;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Orchestrates complexity-based model selection and safe ordered failover. */
public final class LlmGateway {
    private final List<OpenAiCompatibleProvider> providers;
    private final LlmRoutingPolicy routingPolicy;
    private final FallbackBank fallbackBank;
    private final Function<LlmTurn, String> fallbackCategory;

    public LlmGateway(OpenAiCompatibleProvider provider, FallbackBank fallbackBank,
                      Function<LlmTurn, String> fallbackCategory) {
        this(List.of(provider), fallbackBank, fallbackCategory, new LlmRoutingPolicy(java.util.Map.of()));
    }
    public LlmGateway(List<OpenAiCompatibleProvider> providers, FallbackBank fallbackBank,
                      Function<LlmTurn, String> fallbackCategory) {
        this(providers, fallbackBank, fallbackCategory, new LlmRoutingPolicy(java.util.Map.of()));
    }
    public LlmGateway(List<OpenAiCompatibleProvider> providers, FallbackBank fallbackBank,
                      Function<LlmTurn, String> fallbackCategory, LlmRoutingPolicy routingPolicy) {
        this.providers = providers == null ? List.of() : List.copyOf(providers);
        if (this.providers.isEmpty()) throw new IllegalArgumentException("At least one LLM provider is required");
        this.fallbackBank = fallbackBank;
        this.fallbackCategory = fallbackCategory == null ? ignored -> "general" : fallbackCategory;
        this.routingPolicy = routingPolicy == null ? new LlmRoutingPolicy(java.util.Map.of()) : routingPolicy;
    }

    public CompletableFuture<LlmReply> respond(LlmTurn turn) {
        return completeWithFallback(0, turn, null, routingPolicy.order(turn, providers)).exceptionally(error -> {
            String speech = fallbackBank.find(fallbackCategory.apply(turn)).orElse(
                    "Сейчас я не могу связаться со своими мыслями. Попробуй ещё раз немного позже.");
            return new LlmReply(speech, "LLM unavailable: " + rootMessage(error), List.of(), true, "fallback-bank");
        });
    }

    public CompletableFuture<LlmReply> stream(LlmTurn turn, java.util.function.Consumer<String> sentenceConsumer) {
        java.util.concurrent.atomic.AtomicBoolean emitted = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.function.Consumer<String> tracked = sentence -> {
            emitted.set(true);
            sentenceConsumer.accept(sentence);
        };
        List<OpenAiCompatibleProvider> ordered = routingPolicy.order(turn, providers);
        return streamWithFallback(0, turn, tracked, emitted, null, ordered).exceptionally(error -> {
            if (emitted.get()) return new LlmReply("", "LLM provider failed after partial output",
                    List.of(), true, "partial-stream");
            String speech = fallbackBank.find(fallbackCategory.apply(turn)).orElse(
                    "Сейчас я не могу связаться со своими мыслями. Попробуй ещё раз немного позже.");
            sentenceConsumer.accept(speech);
            return new LlmReply(speech, "LLM stream unavailable: " + rootMessage(error), List.of(), true, "fallback-bank");
        });
    }

    private CompletableFuture<LlmReply> completeWithFallback(int index, LlmTurn turn, Throwable previous,
                                                               List<OpenAiCompatibleProvider> ordered) {
        if (index >= ordered.size()) return CompletableFuture.failedFuture(
                previous == null ? new IllegalStateException("No LLM provider available") : previous);
        return ordered.get(index).complete(turn).handle((reply, error) -> {
            if (error == null && reply != null) return CompletableFuture.completedFuture(reply);
            Throwable cause = error == null ? new IllegalStateException("Empty LLM response")
                    : (error.getCause() == null ? error : error.getCause());
            return completeWithFallback(index + 1, turn, cause, ordered);
        }).thenCompose(future -> future);
    }

    private CompletableFuture<LlmReply> streamWithFallback(int index, LlmTurn turn,
            java.util.function.Consumer<String> consumer, java.util.concurrent.atomic.AtomicBoolean emitted,
            Throwable previous, List<OpenAiCompatibleProvider> ordered) {
        if (index >= ordered.size()) return CompletableFuture.failedFuture(
                previous == null ? new IllegalStateException("No LLM provider available") : previous);
        return ordered.get(index).stream(turn, consumer).handle((reply, error) -> {
            if (error == null && reply != null) return CompletableFuture.completedFuture(reply);
            if (emitted.get()) return CompletableFuture.<LlmReply>failedFuture(error == null
                    ? new IllegalStateException("LLM stream failed after output")
                    : (error.getCause() == null ? error : error.getCause()));
            Throwable cause = error == null ? new IllegalStateException("Empty LLM stream")
                    : (error.getCause() == null ? error : error.getCause());
            return streamWithFallback(index + 1, turn, consumer, emitted, cause, ordered);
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
