package foreverlive.modid.voice;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Canonical mono 16 kHz / 16-bit PCM WAV framing shared by client and server. */
public final class PcmWav {
    public static final int SAMPLE_RATE = 16_000;
    public static final int MAX_SECONDS = 8;
    public static final int MAX_BYTES = 262_144;
    private static final int HEADER_BYTES = 44;

    private PcmWav() {}

    public static byte[] encode(byte[] pcm) {
        if (pcm == null || pcm.length == 0 || pcm.length > SAMPLE_RATE * 2 * MAX_SECONDS)
            throw new IllegalArgumentException("PCM duration is invalid");
        int dataLength = pcm.length - (pcm.length % 2);
        ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES + dataLength).order(ByteOrder.LITTLE_ENDIAN);
        header.put(new byte[]{'R','I','F','F'}).putInt(36 + dataLength);
        header.put(new byte[]{'W','A','V','E','f','m','t',' '}).putInt(16);
        header.putShort((short) 1).putShort((short) 1).putInt(SAMPLE_RATE);
        header.putInt(SAMPLE_RATE * 2).putShort((short) 2).putShort((short) 16);
        header.put(new byte[]{'d','a','t','a'}).putInt(dataLength).put(pcm, 0, dataLength);
        return header.array();
    }

    public static int validateAndGetDurationMillis(byte[] wav) {
        if (wav == null || wav.length < HEADER_BYTES || wav.length > MAX_BYTES)
            throw new IllegalArgumentException("Audio payload size is invalid");
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if (b.get() != 'R' || b.get() != 'I' || b.get() != 'F' || b.get() != 'F')
            throw new IllegalArgumentException("Audio must be WAV");
        b.position(8);
        if (b.get() != 'W' || b.get() != 'A' || b.get() != 'V' || b.get() != 'E')
            throw new IllegalArgumentException("Invalid WAV container");
        b.position(20);
        int format = Short.toUnsignedInt(b.getShort());
        int channels = Short.toUnsignedInt(b.getShort());
        int rate = b.getInt();
        int byteRate = b.getInt();
        int align = Short.toUnsignedInt(b.getShort());
        int bits = Short.toUnsignedInt(b.getShort());
        b.position(40);
        int dataLength = b.getInt();
        if (format != 1 || channels != 1 || rate != SAMPLE_RATE || byteRate != SAMPLE_RATE * 2
                || align != 2 || bits != 16 || dataLength <= 0 || dataLength != wav.length - HEADER_BYTES
                || dataLength % 2 != 0)
            throw new IllegalArgumentException("Unsupported WAV format");
        int duration = dataLength * 1000 / byteRate;
        if (duration > MAX_SECONDS * 1000)
            throw new IllegalArgumentException("Audio exceeds 8 second limit");
        return duration;
    }
}
