package foreverlive.modid.voice;

import java.util.concurrent.CompletableFuture;

/** Server-side speech-to-text adapter. Audio is transient and must not be persisted by providers. */
public interface SttProvider {
    CompletableFuture<String> transcribe(byte[] wavAudio);
}
