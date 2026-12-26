package foreverlive.modid.voice;

import java.util.concurrent.CompletableFuture;

/** Server-side synthesis of one ordered speech chunk. Returned audio is transient WAV data. */
public interface TtsProvider {
    CompletableFuture<byte[]> synthesize(String text);
}
