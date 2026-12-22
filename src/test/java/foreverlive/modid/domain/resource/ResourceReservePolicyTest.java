package foreverlive.modid.domain.resource;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ResourceReservePolicyTest {
    @Test void doesNotTriggerRepeatedSmallPurchasesAboveReorderPoint() {
        var decision = ResourceReservePolicy.evaluate(7, 0, 0, 8, 3, false);
        assertFalse(decision.replenishmentRequired());
        assertEquals(0, decision.amountToAcquire());
    }

    @Test void startsOneBulkReplenishmentAtReorderPoint() {
        var decision = ResourceReservePolicy.evaluate(3, 0, 0, 8, 3, false);
        assertTrue(decision.replenishmentRequired());
        assertEquals(5, decision.amountToAcquire());
    }

    @Test void activeCycleContinuesUntilTargetReserveIsRestored() {
        var stillActive = ResourceReservePolicy.evaluate(5, 0, 0, 8, 3, true);
        assertTrue(stillActive.replenishmentRequired());
        assertEquals(3, stillActive.amountToAcquire());

        var complete = ResourceReservePolicy.evaluate(8, 0, 0, 8, 3, true);
        assertFalse(complete.replenishmentRequired());
    }

    @Test void committedAndIncomingStockAffectTheStockPosition() {
        var decision = ResourceReservePolicy.evaluate(8, 2, 1, 8, 3, false);
        assertFalse(decision.replenishmentRequired());
        assertEquals(7, decision.stockPosition());
    }

    @Test void rejectsInvalidReserveConfiguration() {
        assertThrows(IllegalArgumentException.class,
                () -> ResourceReservePolicy.evaluate(0, 0, 0, 4, 5, false));
    }
}
