package foreverlive.modid.domain.intent;
/** Lifecycle of an intention; terminal states are never silently reopened. */
public enum IntentStatus {
 ACTIVE, SUSPENDED, COMPLETED, ABANDONED, EXPIRED;
 public boolean isTerminal() { return this == COMPLETED || this == ABANDONED || this == EXPIRED; }
}
