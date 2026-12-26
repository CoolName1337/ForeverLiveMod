package foreverlive.modid.llm;

import java.util.List;

/** Structured model result. Proposed operations are data, not executable commands. */
public record LlmReply(String speech, String developerInsight, List<ProposedOperation> operations,
                       boolean fallback, String providerId) {
    public LlmReply {
        speech = speech == null ? "" : speech.substring(0, Math.min(2400, speech.length()));
        developerInsight = developerInsight == null ? "" : developerInsight.substring(0, Math.min(1200, developerInsight.length()));
        operations = operations == null ? List.of() : List.copyOf(operations.subList(0, Math.min(8, operations.size())));
    }
    public record ProposedOperation(String type, String target, String payload) {
        public ProposedOperation {
            type = safe(type, 48); target = safe(target, 96); payload = safe(payload, 512);
        }
        private static String safe(String value, int max) {
            if (value == null) return "";
            String s = value.replaceAll("[\\p{Cntrl}]", " ");
            return s.substring(0, Math.min(max, s.length()));
        }
    }
}
