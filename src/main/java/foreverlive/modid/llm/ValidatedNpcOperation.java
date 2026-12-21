package foreverlive.modid.llm;
public record ValidatedNpcOperation(Kind kind,String target,String payload) {
 public enum Kind { NONE, WALK_TO, OFFER_QUEST, ACCEPT_QUEST, CHANGE_RELATIONSHIP, SET_BEHAVIOR }
}
