package foreverlive.modid.llm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Selects an economical or powerful model from request complexity, preserving failover order. */
public final class LlmRoutingPolicy {
    public record Profile(String id, String tier, int priority) {
        public Profile {
            id = id == null ? "" : id;
            tier = tier == null ? "balanced" : tier.toLowerCase(Locale.ROOT);
            if (!tier.equals("economy") && !tier.equals("balanced") && !tier.equals("premium")) tier = "balanced";
        }
    }
    private final Map<String, Profile> profiles;
    public LlmRoutingPolicy(Map<String, Profile> profiles) {
        this.profiles = profiles == null ? Map.of() : Map.copyOf(profiles);
    }
    public List<OpenAiCompatibleProvider> order(LlmTurn turn, List<OpenAiCompatibleProvider> providers) {
        if (providers == null || providers.size() < 2) return providers == null ? List.of() : List.copyOf(providers);
        int complexity = complexity(turn);
        String preferred = complexity >= 55 ? "premium" : complexity >= 25 ? "balanced" : "economy";
        List<OpenAiCompatibleProvider> result = new ArrayList<>(providers);
        result.sort(Comparator
                .comparingInt((OpenAiCompatibleProvider provider) -> tierDistance(tier(provider), preferred))
                .thenComparingInt(provider -> priority(provider))
                .thenComparingInt(providers::indexOf));
        return List.copyOf(result);
    }
    public static int complexity(LlmTurn turn) {
        if (turn == null) return 0;
        String text = (turn.userText() + " " + turn.compactContext()).toLowerCase(Locale.ROOT);
        int score = 0;
        if (turn.userText().length() > 220) score += 12;
        if (turn.compactContext().length() > 3500) score += 12;
        if (turn.compactContext().length() > 6500) score += 10;
        String[] signals = {"план", "спланиру", "организ", "построй", "проект", "стратег",
                "объясни", "подробно", "сравни", "проанализ", "реши", "почему", "несколько шаг",
                "запомни", "вспомни", "договор", "отношен", "задач", "ресурс"};
        for (String signal : signals) if (text.contains(signal)) score += 8;
        if (text.contains("walk_to") || text.contains("offer_quest") || text.contains("change_relationship")) score += 12;
        if (turn.userText().length() > 600) score += 12;
        return Math.min(100, score);
    }
    private String tier(OpenAiCompatibleProvider provider) {
        Profile profile = profiles.get(provider.profileId());
        return profile == null ? "balanced" : profile.tier();
    }
    private int priority(OpenAiCompatibleProvider provider) {
        Profile profile = profiles.get(provider.profileId());
        return profile == null ? 0 : profile.priority();
    }
    private static int tierDistance(String tier, String preferred) {
        if (preferred.equals("balanced")) return switch (tier) {
            case "balanced" -> 0;
            case "economy" -> 1;
            case "premium" -> 2;
            default -> 1;
        };
        return Math.abs(rank(tier) - rank(preferred));
    }
    private static int rank(String tier) {
        return switch (tier) { case "economy" -> 0; case "balanced" -> 1; case "premium" -> 2; default -> 1; };
    }
}
