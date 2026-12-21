package foreverlive.modid.llm;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SpeechSentenceBufferTest {
    @Test
    void emitsOnlyCompleteSentencesAndKeepsRemainder() {
        SpeechSentenceBuffer buffer = new SpeechSentenceBuffer();
        assertTrue(buffer.append("Hello, ").isEmpty());
        assertEquals(java.util.List.of("Hello!"), buffer.append("Hello! How are"));
        assertEquals("How are you?", buffer.append(" you?").get(0));
        assertEquals("", buffer.finish());
    }

    @Test
    void flushesFinalUnpunctuatedText() {
        SpeechSentenceBuffer buffer = new SpeechSentenceBuffer();
        assertTrue(buffer.append("A final fragment").isEmpty());
        assertEquals("A final fragment", buffer.finish());
    }
}
