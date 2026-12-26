package foreverlive.modid.S2C;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Developer action: ask one NPC to consider one currently open market offer. */
public record WorkMarketAssignPayload(String offerId, String workerId) implements CustomPacketPayload {
    public static final Type<WorkMarketAssignPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("forever_live", "work_market_assign"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WorkMarketAssignPayload> CODEC =
            StreamCodec.of((buf, value) -> {
                buf.writeUtf(value.offerId(), 36);
                buf.writeUtf(value.workerId(), 36);
            }, buf -> new WorkMarketAssignPayload(buf.readUtf(36), buf.readUtf(36)));

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
