package foreverlive.modid.llm;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Orchestrates asynchronous inference and safe fallback without blocking game ticks.
 * Provider output is never promoted to the fallback bank automatically: generated text
 * may contain fabricated world facts and is not a trustworthy cache entry.
 */
public final class LlmGateway {
    private final OpenAiCompatibleProvider provider;
    private final FallbackBank fallbackBank;
    private final Function<LlmTurn, String> fallbackCategory;

    public LlmGateway(OpenAiCompatibleProvider provider, FallbackBank fallbackBank,
                      Function<LlmTurn, String> fallbackCategory) {
        this.provider = provider;
        this.fallbackBank = fallbackBank;
        this.fallbackCategory = fallbackCategory == null ? ignored -> "general" : fallbackCategory;
    }

    public CompletableFuture<LlmReply> respond(LlmTurn turn) {
        return provider.complete(turn).exceptionally(error -> {
            String category = fallbackCategory.apply(turn);
            String speech = fallbackBank.find(category).orElse(
                    "Сейчас я не могу связаться со своими мыслями. Попробуй ещё раз немного позже.");
            return new LlmReply(speech, "LLM unavailable: " + rootMessage(error),
                    java.util.List.of(), true, "fallback-bank");
        });
    }

    public CompletableFuture<LlmReply> stream(LlmTurn turn, java.util.function.Consumer<String> sentenceConsumer) {
        return provider.stream(turn, sentenceConsumer).exceptionally(error -> {
            String category = fallbackCategory.apply(turn);
            String speech = fallbackBank.find(category).orElse(
                    "Сейчас я не могу связаться со своими мыслями. Попробуй ещё раз немного позже.");
            sentenceConsumer.accept(speech);
            return new LlmReply(speech, "LLM stream unavailable: " + rootMessage(error),
                    java.util.List.of(), true, "fallback-bank");
        });
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName()
                : message.substring(0, Math.min(180, message.length()));
    }
}
