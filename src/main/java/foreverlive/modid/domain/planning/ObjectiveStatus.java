package foreverlive.modid.domain.planning;
public enum ObjectiveStatus {
 ACTIVE, SUSPENDED, COMPLETED, ABANDONED, EXPIRED;
 public boolean isTerminal(){return this==COMPLETED||this==ABANDONED||this==EXPIRED;}
}