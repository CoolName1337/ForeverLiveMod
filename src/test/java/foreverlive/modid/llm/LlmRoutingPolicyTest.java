package foreverlive.modid.llm;

import org.junit.jupiter.api.Test;
import java.util.Map;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class LlmRoutingPolicyTest {
    @Test void simpleUtterancePrefersEconomy() {
        LlmTurn turn = new LlmTurn("a","NPC","p","Привет!","Короткий контекст","c",1);
        assertTrue(LlmRoutingPolicy.complexity(turn) < 25);
    }
    @Test void planningRequestGetsHigherComplexity() {
        LlmTurn turn = new LlmTurn("a","NPC","p",
                "Составь подробный план проекта и организуй сбор ресурсов, сравни варианты",
                "Контекст мира ".repeat(300),"c",1);
        assertTrue(LlmRoutingPolicy.complexity(turn) >= 55);
    }
    @Test void simpleRequestsChooseEconomyAndComplexRequestsChoosePremium() {
        var economy = new OpenAiCompatibleProvider(new LlmProviderConfig("cheap",
                URI.create("https://example.test/v1/chat/completions"), "cheap-model", List.of(),
                Duration.ofSeconds(5), 128, true));
        var premium = new OpenAiCompatibleProvider(new LlmProviderConfig("strong",
                URI.create("https://example.test/v1/chat/completions"), "strong-model", List.of(),
                Duration.ofSeconds(5), 128, true));
        var policy = new LlmRoutingPolicy(Map.of(
                "cheap", new LlmRoutingPolicy.Profile("cheap", "economy", 10),
                "strong", new LlmRoutingPolicy.Profile("strong", "premium", 10)));
        var simple = new LlmTurn("a","NPC","p","Привет","Короткий контекст","c",1);
        var complex = new LlmTurn("a","NPC","p",
                "Составь подробный план проекта и организуй сбор ресурсов, сравни варианты",
                "Контекст мира ".repeat(300),"c",1);
        assertEquals("cheap", policy.order(simple, List.of(economy, premium)).get(0).profileId());
        assertEquals("strong", policy.order(complex, List.of(economy, premium)).get(0).profileId());
    }
    @Test void unknownTierFallsBackToBalanced() {
        var profile = new LlmRoutingPolicy.Profile("x","something-else",10);
        assertEquals("balanced", profile.tier());
    }
}
