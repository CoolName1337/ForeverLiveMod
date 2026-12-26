package foreverlive.modid.domain.planning;
public enum PlanStatus { DRAFT, ACTIVE, SUSPENDED, COMPLETED, ABANDONED;
 public boolean isTerminal(){return this==COMPLETED||this==ABANDONED;}
}