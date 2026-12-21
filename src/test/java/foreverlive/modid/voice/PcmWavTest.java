package foreverlive.modid.voice;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PcmWavTest {
    @Test
    void encodesAndValidatesCanonicalMonoPcm() {
        byte[] pcm = new byte[PcmWav.SAMPLE_RATE * 2];
        byte[] wav = PcmWav.encode(pcm);
        assertEquals(1000, PcmWav.validateAndGetDurationMillis(wav));
    }

    @Test
    void rejectsPayloadsOverTheTransportLimit() {
        assertThrows(IllegalArgumentException.class,
                () -> PcmWav.validateAndGetDurationMillis(new byte[PcmWav.MAX_BYTES + 1]));
    }

    @Test
    void rejectsUnsupportedSampleRate() {
        byte[] wav = PcmWav.encode(new byte[3200]);
        wav[24] = (byte) 0x80;
        wav[25] = 0x3e; // 16000 -> mutate to an unsupported rate
        wav[26] = 0;
        wav[27] = 0;
        assertThrows(IllegalArgumentException.class, () -> PcmWav.validateAndGetDurationMillis(wav));
    }

    @Test
    void rejectsMalformedDataLength() {
        byte[] wav = PcmWav.encode(new byte[3200]);
        wav[40] = 0;
        wav[41] = 0;
        wav[42] = 0;
        wav[43] = 0;
        assertThrows(IllegalArgumentException.class, () -> PcmWav.validateAndGetDurationMillis(wav));
    }
}
