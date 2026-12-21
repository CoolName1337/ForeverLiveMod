package foreverlive.modid.llm;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Orchestrates bounded context, async inference and safe fallback without blocking game ticks. */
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
        return provider.complete(turn).thenApply(reply -> {
            if (!reply.speech().isBlank()) fallbackBank.remember(fallbackCategory.apply(turn), reply.speech());
            return reply;
        }).exceptionally(error -> {
            String category = fallbackCategory.apply(turn);
            String speech = fallbackBank.find(category).orElse("Сейчас я не могу связаться со своими мыслями. Попробуй ещё раз немного позже.");
            return new LlmReply(speech, "LLM unavailable: " + rootMessage(error), java.util.List.of(), true, "fallback-bank");
        });
    }
    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName() : message.substring(0, Math.min(180, message.length()));
    }
}
