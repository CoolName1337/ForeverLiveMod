package foreverlive.modid.S2C;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
public record NpcDialogueResponsePayload(int entityId,String speech,String developerInsight,boolean success) implements CustomPacketPayload {
 public static final Type<NpcDialogueResponsePayload> ID=new Type<>(Identifier.fromNamespaceAndPath("forever_live","npc_dialogue_response"));
 public static final StreamCodec<RegistryFriendlyByteBuf,NpcDialogueResponsePayload> CODEC=StreamCodec.of(
  (b,v)->{b.writeVarInt(v.entityId());b.writeUtf(v.speech(),2400);b.writeUtf(v.developerInsight(),1200);b.writeBoolean(v.success());},
  b->new NpcDialogueResponsePayload(b.readVarInt(),b.readUtf(2400),b.readUtf(1200),b.readBoolean()));
 public Type<? extends CustomPacketPayload> type(){return ID;}
}
