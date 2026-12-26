package foreverlive.modid.S2C;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Guided Job Board project creation request. Template ids are validated again on the server. */
public record WorkProjectCreatePayload(String founderId, int template, long amount,
                                       String rewardId, long rewardAmount) implements CustomPacketPayload {
    public static final Type<WorkProjectCreatePayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("forever_live", "work_project_create"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WorkProjectCreatePayload> CODEC =
            StreamCodec.of((buf, value) -> {
                buf.writeUtf(value.founderId(), 36);
                buf.writeVarInt(value.template());
                buf.writeVarLong(value.amount());
                buf.writeUtf(value.rewardId(), 128);
                buf.writeVarLong(value.rewardAmount());
            }, buf -> new WorkProjectCreatePayload(buf.readUtf(36), buf.readVarInt(),
                    buf.readVarLong(), buf.readUtf(128), buf.readVarLong()));

    public WorkProjectCreatePayload {
        if (founderId == null || founderId.length() > 36) throw new IllegalArgumentException("Invalid founder id");
        if (template < 0 || template > 1) throw new IllegalArgumentException("Invalid project template");
        if (amount < 1 || amount > 4096) throw new IllegalArgumentException("Invalid project amount");
        if (rewardId == null || rewardId.length() > 128) throw new IllegalArgumentException("Invalid reward id");
        if (rewardAmount < 1 || rewardAmount > 64) throw new IllegalArgumentException("Invalid reward amount");
    }

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
