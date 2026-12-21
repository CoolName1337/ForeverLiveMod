package foreverlive.modid.llm;

/** Small, bounded request DTO. Never pass Minecraft entities or world objects to a provider. */
public record LlmTurn(String actorId, String actorName, String playerId, String userText,
                      String compactContext, String conversationId, long contextRevision) {
    public LlmTurn {
        actorId = bounded(actorId, 64); actorName = bounded(actorName, 64);
        playerId = bounded(playerId, 64); userText = bounded(userText, 2000);
        compactContext = bounded(compactContext, 9000); conversationId = bounded(conversationId, 96);
    }
    private static String bounded(String value, int max) {
        if (value == null) return "";
        String clean = value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ");
        return clean.length() <= max ? clean : clean.substring(0, max);
    }
}
