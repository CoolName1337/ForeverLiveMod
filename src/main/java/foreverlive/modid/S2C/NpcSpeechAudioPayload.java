package foreverlive.modid.S2C;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One ordered TTS sentence. Sequence is scoped to conversationId + entityId. */
public record NpcSpeechAudioPayload(int entityId, String conversationId, int sequence,
                                    boolean last, byte[] wavAudio) implements CustomPacketPayload {
    public static final int MAX_BYTES = 262144;
    public static final Type<NpcSpeechAudioPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("forever_live", "npc_speech_audio"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NpcSpeechAudioPayload> CODEC = StreamCodec.of(
            (b, v) -> {
                if (v.wavAudio == null || v.wavAudio.length > MAX_BYTES) throw new IllegalArgumentException("TTS chunk too large");
                b.writeVarInt(v.entityId); b.writeUtf(v.conversationId, 96);
                b.writeVarInt(v.sequence); b.writeBoolean(v.last); b.writeByteArray(v.wavAudio);
            },
            b -> new NpcSpeechAudioPayload(b.readVarInt(), b.readUtf(96), b.readVarInt(),
                    b.readBoolean(), b.readByteArray(MAX_BYTES)));
    public NpcSpeechAudioPayload {
        conversationId = conversationId == null ? "" : conversationId;
        wavAudio = wavAudio == null ? new byte[0] : wavAudio.clone();
        if (conversationId.length() > 96 || sequence < 0 || wavAudio.length > MAX_BYTES)
            throw new IllegalArgumentException("Invalid TTS chunk");
    }
    @Override public byte[] wavAudio() { return wavAudio.clone(); }
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
