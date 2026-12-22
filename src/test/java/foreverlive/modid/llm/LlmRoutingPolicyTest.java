package foreverlive.modid.llm;

import org.junit.jupiter.api.Test;
import java.util.Map;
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
    @Test void unknownTierFallsBackToBalanced() {
        var profile = new LlmRoutingPolicy.Profile("x","something-else",10);
        assertEquals("balanced", profile.tier());
    }
}
