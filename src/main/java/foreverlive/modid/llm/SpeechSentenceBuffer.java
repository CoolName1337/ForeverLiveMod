package foreverlive.modid.llm;

import java.util.ArrayList;
import java.util.List;

/** Holds streamed speech text until sentence boundaries make a TTS chunk safe to synthesize. */
public final class SpeechSentenceBuffer {
    private final StringBuilder pending = new StringBuilder();

    public List<String> append(String text) {
        if (text != null) pending.append(text);
        ArrayList<String> ready = new ArrayList<>();
        for (int i = 0; i < pending.length(); i++) {
            char ch = pending.charAt(i);
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') {
                String sentence = pending.substring(0, i + 1).trim();
                if (!sentence.isEmpty()) ready.add(sentence);
                pending.delete(0, i + 1);
                i = -1;
            }
        }
        return ready;
    }

    public String finish() {
        String remaining = pending.toString().trim();
        pending.setLength(0);
        return remaining;
    }
}
