package foreverlive.modid.S2C;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
public record NpcDialogueRequestPayload(int entityId, String text, String conversationId) implements CustomPacketPayload {
 public static final Type<NpcDialogueRequestPayload> ID=new Type<>(Identifier.fromNamespaceAndPath("forever_live","npc_dialogue_request"));
 public static final StreamCodec<RegistryFriendlyByteBuf,NpcDialogueRequestPayload> CODEC=StreamCodec.of(
  (b,v)->{b.writeVarInt(v.entityId());b.writeUtf(v.text(),1800);b.writeUtf(v.conversationId(),96);},
  b->new NpcDialogueRequestPayload(b.readVarInt(),b.readUtf(1800),b.readUtf(96)));
 public Type<? extends CustomPacketPayload> type(){return ID;}
}
