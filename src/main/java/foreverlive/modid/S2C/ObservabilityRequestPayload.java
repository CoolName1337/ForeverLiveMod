package foreverlive.modid.S2C;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client request for a dashboard snapshot or journal updates after a cursor. */
public record ObservabilityRequestPayload(boolean fullSnapshot, long cursor)
        implements CustomPacketPayload {
    public static final Type<ObservabilityRequestPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("forever_live", "observability_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ObservabilityRequestPayload> CODEC =
            StreamCodec.of((buf, value) -> {
                buf.writeBoolean(value.fullSnapshot());
                buf.writeLong(value.cursor());
            }, buf -> new ObservabilityRequestPayload(buf.readBoolean(), buf.readLong()));

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}