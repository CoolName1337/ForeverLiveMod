package foreverlive.modid.voice;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Edge TTS adapter backed by the community edge-tts Python package.
 * Requires Python + "python -m pip install edge-tts" and FFmpeg on the server host.
 * Microsoft Edge Read Aloud is an unofficial service and can change without notice.
 */
public final class EdgeTtsProvider implements TtsProvider {
    private final String voice;
    private final String python;
    private final String ffmpeg;
    private final Duration timeout;

    public EdgeTtsProvider(String voice, String python, String ffmpeg, Duration timeout) {
        this.voice = voice == null || voice.isBlank() ? "ru-RU-DmitryNeural" : voice.trim();
        this.python = python == null || python.isBlank() ? "python" : python.trim();
        this.ffmpeg = ffmpeg == null || ffmpeg.isBlank() ? "ffmpeg" : ffmpeg.trim();
        this.timeout = timeout == null ? Duration.ofSeconds(35) : timeout;
    }

    @Override public CompletableFuture<byte[]> synthesize(String text) {
        String input = text == null ? "" : text.trim();
        if (input.isEmpty() || input.length() > 500)
            return CompletableFuture.failedFuture(new IllegalArgumentException("TTS chunk length is invalid"));
        return CompletableFuture.supplyAsync(() -> synthesizeBlocking(input));
    }

    private byte[] synthesizeBlocking(String text) {
        Path directory = null;
        try {
            directory = Files.createTempDirectory("foreverlive-edge-");
            Path mp3 = directory.resolve("speech.mp3");
            Path wav = directory.resolve("speech.wav");
            run(List.of(python, "-m", "edge_tts", "--voice", voice, "--text", text, "--write-media", mp3.toString()));
            run(List.of(ffmpeg, "-nostdin", "-y", "-i", mp3.toString(), "-ac", "1", "-ar", "16000",
                    "-c:a", "pcm_s16le", "-f", "wav", wav.toString()));
            byte[] audio = Files.readAllBytes(wav);
            if (audio.length < 44 || audio.length > 262144
                    || audio[0] != 'R' || audio[1] != 'I' || audio[2] != 'F' || audio[3] != 'F'
                    || audio[8] != 'W' || audio[9] != 'A' || audio[10] != 'V' || audio[11] != 'E')
                throw new IllegalStateException("Edge TTS produced invalid or oversized WAV audio");
            return audio;
        } catch (Exception exception) {
            throw new IllegalStateException("Edge TTS failed: " + exception.getClass().getSimpleName()
                    + ". Check Python, edge-tts package and FFmpeg installation.", exception);
        } finally {
            if (directory != null) {
                try (var files = Files.walk(directory)) {
                    files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                        try { Files.deleteIfExists(path); } catch (IOException ignored) {}
                    });
                } catch (IOException ignored) {}
            }
        }
    }

    private void run(List<String> command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true)\n                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new IOException("External TTS process timed out");
        }
        if (process.exitValue() != 0) {
            String details = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            throw new IOException("External TTS process exited " + process.exitValue() + ": "
                    + details.substring(0, Math.min(details.length(), 1000)));
        }
    }
}
