package foreverlive.modid.voice;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class ProviderFailoverTest {
    @Test
    void sttFallsThroughInConfiguredOrderAndStopsOnFirstSuccess() {
        AtomicInteger firstCalls = new AtomicInteger();
        AtomicInteger secondCalls = new AtomicInteger();
        SttProvider first = audio -> {
            firstCalls.incrementAndGet();
            return CompletableFuture.failedFuture(new IllegalStateException("rate limited"));
        };
        SttProvider second = audio -> {
            secondCalls.incrementAndGet();
            return CompletableFuture.completedFuture("hello");
        };

        String transcript = new FallbackSttProvider(List.of(first, second)).transcribe(new byte[]{1}).join();

        assertEquals("hello", transcript);
        assertEquals(1, firstCalls.get());
        assertEquals(1, secondCalls.get());
    }

    @Test
    void ttsFallsThroughInConfiguredOrderAndStopsOnFirstSuccess() {
        AtomicInteger firstCalls = new AtomicInteger();
        AtomicInteger secondCalls = new AtomicInteger();
        byte[] expected = new byte[44];
        TtsProvider first = text -> {
            firstCalls.incrementAndGet();
            return CompletableFuture.failedFuture(new IllegalStateException("quota exhausted"));
        };
        TtsProvider second = text -> {
            secondCalls.incrementAndGet();
            return CompletableFuture.completedFuture(expected);
        };

        byte[] audio = new FallbackTtsProvider(List.of(first, second)).synthesize("hello").join();

        assertSame(expected, audio);
        assertEquals(1, firstCalls.get());
        assertEquals(1, secondCalls.get());
    }
}
