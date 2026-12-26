package foreverlive.modid.domain.resource;

import java.util.Objects;

/**
 * Generic replenishment hysteresis for any resource stock.
 *
 * <p>A stock is not replenished whenever it falls below its target. A new
 * replenishment cycle starts only at or below the reorder point, then remains
 * active until the target reserve is restored. Committed stock is unavailable;
 * incoming stock counts toward the stock position to avoid duplicate requests.</p>
 */
public final class ResourceReservePolicy {
    private ResourceReservePolicy() { }

    public record Decision(boolean replenishmentRequired, long amountToAcquire,
                           long stockPosition, String explanation) {
        public Decision {
            if (amountToAcquire < 0L || stockPosition < 0L) {
                throw new IllegalArgumentException("Resource quantities must not be negative");
            }
            explanation = Objects.requireNonNullElse(explanation, "");
        }
    }

    public static Decision evaluate(long onHand, long committed, long incoming,
                                    long targetReserve, long reorderPoint,
                                    boolean replenishmentAlreadyActive) {
        if (onHand < 0L || committed < 0L || incoming < 0L
                || targetReserve < 0L || reorderPoint < 0L) {
            throw new IllegalArgumentException("Resource quantities must not be negative");
        }
        if (reorderPoint > targetReserve) {
            throw new IllegalArgumentException("reorderPoint cannot exceed targetReserve");
        }

        long availableOnHand = Math.max(0L, onHand - committed);
        long stockPosition = Math.addExact(availableOnHand, incoming);
        boolean required = replenishmentAlreadyActive
                ? stockPosition < targetReserve
                : stockPosition <= reorderPoint;
        long amount = required ? targetReserve - stockPosition : 0L;
        String explanation;
        if (!required) {
            explanation = replenishmentAlreadyActive
                    ? "Target reserve has been restored"
                    : "Stock is above the reorder point; no replenishment cycle is started";
        } else {
            explanation = replenishmentAlreadyActive
                    ? "Existing replenishment cycle remains active until target reserve is restored"
                    : "Stock reached the reorder point; replenish toward the target reserve";
        }
        return new Decision(required, amount, stockPosition, explanation);
    }
}
