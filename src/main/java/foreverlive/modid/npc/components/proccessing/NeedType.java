package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.domain.agent.NeedId;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Minecraft-side registry/configuration and network representation of available needs. */
public enum NeedType {
    HUNGER(true), THIRST(true), SLEEP(true), POOP(true),
    SAFETY(false), SOCIAL(false), EXPLORE(false), IDLE(false);

    private final boolean persistent;
    NeedType(boolean persistent) { this.persistent = persistent; }
    public boolean isPersistent() { return persistent; }

    /** Translate this runtime-facing enum value into its domain identity. */
    public NeedId id() {
        return switch (this) {
            case HUNGER -> NeedId.HUNGER;
            case THIRST -> NeedId.THIRST;
            case SLEEP -> NeedId.SLEEP;
            case POOP -> NeedId.POOP;
            case SAFETY -> NeedId.SAFETY;
            case SOCIAL -> NeedId.SOCIAL;
            case EXPLORE -> NeedId.EXPLORE;
            case IDLE -> NeedId.IDLE;
        };
    }
    public static final StreamCodec<ByteBuf, NeedType> CODEC = ByteBufCodecs.idMapper(
            index -> NeedType.values()[index], NeedType::ordinal
    );
}
