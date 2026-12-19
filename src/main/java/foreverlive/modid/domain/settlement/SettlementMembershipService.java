package foreverlive.modid.domain.settlement;

import foreverlive.modid.domain.shared.ActorId;
import java.util.Objects;
import java.util.Optional;

/**
 * Coordinates the primary-settlement membership invariant.
 * Membership is a social relationship, not an order or employment relationship.
 */
public final class SettlementMembershipService {
    private final SettlementRepository settlements;

    public SettlementMembershipService(SettlementRepository settlements) {
        this.settlements = Objects.requireNonNull(settlements, "settlements");
    }

    /** Repeating the same assignment is idempotent; joining a second settlement is rejected. */
    public boolean join(SettlementId settlementId, ActorId residentId) {
        Objects.requireNonNull(settlementId, "settlementId");
        Objects.requireNonNull(residentId, "residentId");

        Optional<Settlement> target = settlements.findById(settlementId);
        if (target.isEmpty()) return false;

        Optional<Settlement> current = settlements.findByResident(residentId);
        if (current.isPresent()) return current.get().id().equals(settlementId);

        return settlements.update(target.get().withResident(residentId));
    }

    /** Removes an agent only when they are currently a member of the given settlement. */
    public boolean leave(SettlementId settlementId, ActorId residentId) {
        Objects.requireNonNull(settlementId, "settlementId");
        Objects.requireNonNull(residentId, "residentId");

        Optional<Settlement> current = settlements.findByResident(residentId);
        if (current.isEmpty() || !current.get().id().equals(settlementId)) return false;
        return settlements.update(current.get().withoutResident(residentId));
    }
}
