package foreverlive.modid.voice;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Direct Java WebSocket client for Microsoft Edge Read Aloud.
 *
 * This is an unofficial integration with a private Microsoft endpoint. It needs no
 * Python, FFmpeg or API key, but Microsoft may change or block the protocol at any time.
 */
public final class EdgeTtsProvider implements TtsProvider {
    private static final Logger LOGGER = LoggerFactory.getLogger("forever_live/voice");
    private static final String TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4";
    private static final String CHROMIUM_VERSION = "143.0.3650.75";
    private static final String ENDPOINT = "wss://api.msedgeservices.com/tts/cognitiveservices/websocket/v1";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0";
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter
            .ofPattern("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
            .withZone(ZoneOffset.UTC);

    private final String voice;
    private final Duration timeout;
    private final HttpClient http;

    public EdgeTtsProvider(String voice, Duration timeout) {
        this.voice = voice == null || voice.isBlank() ? "ru-RU-DmitryNeural" : voice.trim();
        this.timeout = timeout == null ? Duration.ofSeconds(35) : timeout;
        this.http = HttpClient.newBuilder().connectTimeout(this.timeout).build();
    }

    /** Kept as a source-compatible constructor for older local configs/callers. */
    @Deprecated
    public EdgeTtsProvider(String voice, String ignoredPython, String ignoredFfmpeg, Duration timeout) {
        this(voice, timeout);
    }

    @Override
    public CompletableFuture<byte[]> synthesize(String text) {
        String input = text == null ? "" : text.trim();
        if (input.isEmpty() || input.length() > 500) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("TTS chunk length is invalid"));
        }
        return CompletableFuture.supplyAsync(() -> synthesizeBlocking(input));
    }

    private byte[] synthesizeBlocking(String text) {
        String connectionId = uuid();
        String requestId = uuid();
        String timestamp = TIMESTAMP.format(Instant.now());
        String token = secMsGec();
        URI uri = URI.create(ENDPOINT + "?Ocp-Apim-Subscription-Key=" + TRUSTED_CLIENT_TOKEN
                + "&ConnectionId=" + connectionId
                + "&Sec-MS-GEC=" + token
                + "&Sec-MS-GEC-Version=1-" + CHROMIUM_VERSION);

        CompletableFuture<byte[]> result = new CompletableFuture<>();
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        ByteArrayOutputStream binaryMessage = new ByteArrayOutputStream();
        AtomicBoolean turnEnded = new AtomicBoolean(false);
        StringBuilder textMessage = new StringBuilder();
        AtomicReference<WebSocket> socketRef = new AtomicReference<>();
        AtomicReference<String> remoteError = new AtomicReference<>();

        WebSocket.Listener listener = new WebSocket.Listener() {
            @Override
            public void onOpen(WebSocket webSocket) {
                socketRef.set(webSocket);
                String config = "X-Timestamp:" + timestamp + "\r\n"
                        + "Content-Type:application/json; charset=utf-8\r\n"
                        + "Path:speech.config\r\n\r\n"
                        + "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{"
                        + "\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"},"
                        + "\"outputFormat\":\"riff-24khz-16bit-mono-pcm\"}}}}";
                String locale = voice.contains("-") ? voice.substring(0, voice.lastIndexOf('-')) : "en-US";
                String ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' "
                        + "xml:lang='" + xml(locale) + "'><voice name='" + xml(voice) + "'><prosody rate='0%' pitch='0Hz'>"
                        + xml(text) + "</prosody></voice></speak>";
                String request = "X-RequestId:" + requestId + "\r\n"
                        + "Content-Type:application/ssml+xml\r\n"
                        + "X-Timestamp:" + timestamp + "Z\r\n"
                        + "Path:ssml\r\n\r\n" + ssml;
                webSocket.sendText(config, true)
                        .thenCompose(ignored -> webSocket.sendText(request, true))
                        .whenComplete((ignored, error) -> {
                            if (error != null) result.completeExceptionally(error);
                            else webSocket.request(1);
                        });
            }

            @Override
            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                textMessage.append(data);
                if (!last) {
                    webSocket.request(1);
                    return CompletableFuture.completedFuture(null);
                }
                String frame = textMessage.toString();
                textMessage.setLength(0);
                if (frame.contains("Path:turn.end")) {
                    turnEnded.set(true);
                    if (pcm.size() == 0) result.completeExceptionally(
                            new IllegalStateException("Edge returned turn.end without audio"));
                    else result.complete(pcmToWav(pcm.toByteArray()));
                    webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "done");
                } else if (frame.contains("Path:response") && frame.toLowerCase(Locale.ROOT).contains("error")) {
                    String diagnostic = frame.replaceAll("[\\r\\n\\t]", " ");
                    diagnostic = diagnostic.substring(0, Math.min(500, diagnostic.length()));
                    remoteError.set(diagnostic);
                    result.completeExceptionally(new IllegalStateException("Edge rejected synthesis: " + diagnostic));
                    webSocket.abort();
                } else {
                    webSocket.request(1);
                }
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
                byte[] part = new byte[data.remaining()];
                data.get(part);
                binaryMessage.writeBytes(part);
                if (last) {
                    byte[] message = binaryMessage.toByteArray();
                    binaryMessage.reset();
                    if (message.length >= 2) {
                        int headerLength = ((message[0] & 0xff) << 8) | (message[1] & 0xff);
                        if (headerLength + 2 <= message.length) {
                            String headers = new String(message, 2, headerLength, StandardCharsets.UTF_8);
                            if (headers.contains("Path:audio")) pcm.write(message, headerLength + 2,
                                    message.length - headerLength - 2);
                        }
                    }
                }
                webSocket.request(1);
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public void onError(WebSocket webSocket, Throwable error) {
                result.completeExceptionally(error);
            }

            @Override
            public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
                if (!turnEnded.get()) result.completeExceptionally(
                        new IllegalStateException("Edge WebSocket closed before turn.end (code " + statusCode + ")"));
                return CompletableFuture.completedFuture(null);
            }
        };

        try {
            http.newWebSocketBuilder()
                    .connectTimeout(timeout)
                    .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
                    .header("User-Agent", USER_AGENT)
                    .header("Pragma", "no-cache")
                    .header("Cache-Control", "no-cache")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .header("Cookie", "muid=" + uuid() + ";")
                    .buildAsync(uri, listener)
                    .orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                    .join();
            return result.orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS).join();
        } catch (Exception exception) {
            WebSocket socket = socketRef.get();
            if (socket != null) socket.abort();
            Throwable cause = exception;
            while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
            String detail = remoteError.get();
            String message = cause.getMessage();
            if (message == null || message.isBlank()) message = "(no exception message)";
            message = message.replaceAll("[\\r\\n\\t]", " ");
            message = message.substring(0, Math.min(300, message.length()));
            String diagnostic = "Edge TTS failed: " + cause.getClass().getSimpleName()
                    + ": " + message + (detail == null ? "" : " | server=" + detail);
            LOGGER.warn("[VOICE][TTS][EDGE] {}", diagnostic);
            throw new IllegalStateException(diagnostic
                    + ". Microsoft may have changed or blocked the unofficial Read Aloud protocol.", cause);
        }
    }

    private static String secMsGec() {
        try {
            long unix = Instant.now().getEpochSecond();
            long windows = unix + 11_644_473_600L;
            long rounded = windows - Math.floorMod(windows, 300);
            long ticks = rounded * 10_000_000L;
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((ticks + TRUSTED_CLIENT_TOKEN).getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().withUpperCase().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not generate Edge request token", exception);
        }
    }

    static byte[] pcmToWav(byte[] source) {
        // Edge returns a RIFF PCM stream at 24 kHz. Validate it before resampling to
        // ForeverLive's canonical mono 16 kHz / 16-bit format.
        if (source.length < 44 || source[0] != 'R' || source[1] != 'I'
                || source[2] != 'F' || source[3] != 'F'
                || source[8] != 'W' || source[9] != 'A' || source[10] != 'V' || source[11] != 'E') {
            throw new IllegalStateException("Edge returned an invalid RIFF/WAV stream");
        }
        ByteBuffer b = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN);
        b.position(20);
        int format = Short.toUnsignedInt(b.getShort());
        int channels = Short.toUnsignedInt(b.getShort());
        int rate = b.getInt();
        b.getInt();
        int align = Short.toUnsignedInt(b.getShort());
        int bits = Short.toUnsignedInt(b.getShort());
        int dataOffset = -1, dataLength = -1;
        b.position(12);
        while (b.remaining() >= 8) {
            int chunkStart = b.position();
            int size = b.getInt(chunkStart + 4);
            if (size < 0 || size > b.limit() - chunkStart - 8) break;
            if (source[chunkStart] == 'd' && source[chunkStart + 1] == 'a'
                    && source[chunkStart + 2] == 't' && source[chunkStart + 3] == 'a') {
                dataOffset = chunkStart + 8;
                dataLength = size;
                break;
            }
            b.position(chunkStart + 8 + size + (size & 1));
        }
        if (format != 1 || channels != 1 || rate != 24_000 || align != 2 || bits != 16
                || dataOffset < 0 || dataLength <= 0 || dataLength > source.length - dataOffset) {
            throw new IllegalStateException("Edge returned an unsupported PCM format");
        }
        int samples = dataLength / 2;
        int outputSamples = samples * 2 / 3;
        byte[] output = new byte[outputSamples * 2];
        ByteBuffer input = ByteBuffer.wrap(source, dataOffset, dataLength).slice().order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer out = ByteBuffer.wrap(output).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < outputSamples; i++) {
            // 3:2 decimation with a short box filter to reduce aliasing.
            int sourceIndex = i * 3 / 2;
            int a = input.getShort(sourceIndex * 2);
            int sample = a;
            if ((i & 1) == 1 && sourceIndex + 1 < samples) {
                int next = input.getShort((sourceIndex + 1) * 2);
                sample = (a + next) / 2;
            }
            out.putShort((short) sample);
        }
        return PcmWav.encode(output);
    }

    private static String uuid() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static String xml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
