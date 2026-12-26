package foreverlive.modid.llm;
import java.util.*;
/** Strict allow-list and bounds for model proposals. A validated proposal is still not an authorization to mutate the world. */
public final class LlmOperationValidator {
 private static final int MAX_OPS=8;
 private LlmOperationValidator(){}
 public static List<ValidatedNpcOperation> validate(List<LlmReply.ProposedOperation> proposals) {
  if(proposals==null)return List.of();
  if(proposals.size()>MAX_OPS)throw new IllegalArgumentException("Too many proposed operations");
  List<ValidatedNpcOperation> result=new ArrayList<>();
  for(var proposal:proposals){
   ValidatedNpcOperation.Kind kind;
   try{kind=ValidatedNpcOperation.Kind.valueOf(proposal.type().trim().toUpperCase(Locale.ROOT));}
   catch(Exception e){throw new IllegalArgumentException("Unknown operation type");}
   String target=proposal.target().trim(), payload=proposal.payload().trim();
   if(target.length()>96||payload.length()>512)throw new IllegalArgumentException("Operation field too long");
   if(kind==ValidatedNpcOperation.Kind.WALK_TO && target.isBlank())throw new IllegalArgumentException("WALK_TO requires a known target identifier");
   if(kind==ValidatedNpcOperation.Kind.OFFER_QUEST && (target.isBlank()||payload.isBlank()))throw new IllegalArgumentException("Quest proposal requires a target and bounded quest description");
   if(kind==ValidatedNpcOperation.Kind.CHANGE_RELATIONSHIP && target.isBlank())throw new IllegalArgumentException("Relationship proposal requires a subject");
   result.add(new ValidatedNpcOperation(kind,target,payload));
  }
  return List.copyOf(result);
 }
}
