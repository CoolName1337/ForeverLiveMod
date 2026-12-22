package foreverlive.modid.S2C;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client-to-server transient WAV upload. Never contains provider credentials. */
public record NpcVoiceRequestPayload(int entityId, byte[] wavAudio, String conversationId)
        implements CustomPacketPayload {
    public static final int MAX_AUDIO_BYTES = 262_144;
    public static final Type<NpcVoiceRequestPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("forever_live", "npc_voice_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NpcVoiceRequestPayload> CODEC = StreamCodec.of(
            (buffer, value) -> {
                if (value.wavAudio() == null || value.wavAudio().length > MAX_AUDIO_BYTES)
                    throw new IllegalArgumentException("Voice payload too large");
                buffer.writeVarInt(value.entityId());
                buffer.writeByteArray(value.wavAudio());
                buffer.writeUtf(value.conversationId(), 96);
            },
            buffer -> new NpcVoiceRequestPayload(buffer.readVarInt(),
                    buffer.readByteArray(MAX_AUDIO_BYTES), buffer.readUtf(96)));

    public NpcVoiceRequestPayload {
        wavAudio = wavAudio == null ? new byte[0] : wavAudio.clone();
        conversationId = conversationId == null ? "" : conversationId;
        if (wavAudio.length > MAX_AUDIO_BYTES || conversationId.length() > 96)
            throw new IllegalArgumentException("Voice payload exceeds limits");
    }

    @Override public byte[] wavAudio() { return wavAudio.clone(); }
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
