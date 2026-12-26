package foreverlive.modid.S2C;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client signal that a new utterance is starting and the previous NPC turn must be cancelled. */
public record NpcVoiceCancelPayload() implements CustomPacketPayload {
    public static final Type<NpcVoiceCancelPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("forever_live", "npc_voice_cancel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NpcVoiceCancelPayload> CODEC =
            StreamCodec.unit(new NpcVoiceCancelPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
