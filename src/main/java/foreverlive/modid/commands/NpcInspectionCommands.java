package foreverlive.modid.commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.household.HouseholdSavedData;
import foreverlive.modid.npc.components.proccessing.NeedType;
import foreverlive.modid.settlement.SettlementSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import java.util.UUID;
/** Bounded on-demand inspection; no per-tick polling of the world. */
public final class NpcInspectionCommands {
 private NpcInspectionCommands(){}
 public static void register(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> d){
  d.register(Commands.literal("fl").then(Commands.literal("npc").then(Commands.literal("inspect")
   .then(Commands.argument("entityUuid",StringArgumentType.word()).executes(NpcInspectionCommands::inspect)))));
 }
 private static int inspect(CommandContext<CommandSourceStack> c){
  var source=c.getSource(); UUID uuid;
  try{uuid=UUID.fromString(StringArgumentType.getString(c,"entityUuid"));}
  catch(IllegalArgumentException e){source.sendFailure(Component.literal("Invalid Minecraft entity UUID."));return 0;}
  var entity=source.getLevel().getEntity(uuid);
  if(!(entity instanceof NpcEntity npc)){source.sendFailure(Component.literal("NPC not found in the current dimension."));return 0;}
  var state=npc.agentState();var goal=state.activeGoal();
  var household=HouseholdSavedData.get(source.getServer()).findByMember(npc.actorId());
  var settlement=SettlementSavedData.get(source.getServer()).findByResident(npc.actorId());
  StringBuilder out=new StringBuilder().append("NPC: ").append(npc.getNpcName())
   .append("\nEntity UUID: ").append(npc.getUUID()).append("\nActor ID: ").append(npc.actorId())
   .append("\nPosition: ").append(npc.blockPosition()).append("\nCurrent behavior: ").append(npc.brain.getCurrentGoal())
   .append("\nGoal motivation: ").append(goal==null?0.0f:String.format("%.2f",goal.motivation())).append("\nNeeds:");
  for(NeedType type:NeedType.values()){if(type==NeedType.IDLE)continue;var need=state.getNeed(type.id());if(need!=null)out.append("\n  ").append(type).append(": ").append(String.format("%.1f",need.getValue())).append(" (priority score ").append(String.format("%.2f",need.getScore())).append(")");}
  out.append("\nSocial relations: ").append(state.socialMemory().getRelations().size())
   .append("\nHousehold: ").append(household.map(h->h.name()).orElse("none"))
   .append("\nSettlement: ").append(settlement.map(v->v.name()).orElse("none"));
  source.sendSuccess(()->Component.literal(out.toString()),false);return 1;
 }
}
