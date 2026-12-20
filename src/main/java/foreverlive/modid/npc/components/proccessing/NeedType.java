package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.domain.agent.NeedId;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Minecraft-side registry/configuration and network representation of available needs. */
public enum NeedType {
    HUNGER(true, true), THIRST(true, true), SLEEP(true, true), POOP(true, true),
    SAFETY(false, false), SOCIAL(false, false), EXPLORE(false, true), IDLE(false, false);

    private final boolean persistent;
    private final boolean decaysOverTime;

    NeedType(boolean persistent, boolean decaysOverTime) {
        this.persistent = persistent;
        this.decaysOverTime = decaysOverTime;
    }

    public boolean isPersistent() { return persistent; }
    public boolean decaysOverTime() { return decaysOverTime; }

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
