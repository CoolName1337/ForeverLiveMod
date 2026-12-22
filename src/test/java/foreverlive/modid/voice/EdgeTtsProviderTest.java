package foreverlive.modid.voice;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class EdgeTtsProviderTest {
    @Test
    void convertsEdge24KhzPcmToCanonical16KhzWav() {
        int sampleCount = 24_000;
        byte[] source = new byte[44 + sampleCount * 2];
        ByteBuffer wav = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN);
        wav.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(source.length - 8);
        wav.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '}).putInt(16);
        wav.putShort((short) 1).putShort((short) 1).putInt(24_000);
        wav.putInt(48_000).putShort((short) 2).putShort((short) 16);
        wav.put(new byte[]{'d', 'a', 't', 'a'}).putInt(sampleCount * 2);
        while (wav.hasRemaining()) wav.putShort((short) 1200);

        byte[] converted = EdgeTtsProvider.pcmToWav(source);

        assertEquals(1_000, PcmWav.validateAndGetDurationMillis(converted));
        assertEquals(44 + 16_000 * 2, converted.length);
    }

    @Test
    void rejectsNonWavEdgePayload() {
        assertThrows(IllegalStateException.class, () -> EdgeTtsProvider.pcmToWav(new byte[64]));
    }
}
