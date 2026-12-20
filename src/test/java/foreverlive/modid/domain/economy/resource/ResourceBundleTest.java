package foreverlive.modid.domain.economy.resource;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ResourceBundleTest {
    private static final ResourceId OAK_LOG = new ResourceId("minecraft:oak_log");
    private static final ResourceId STICK = new ResourceId("minecraft:stick");

    @Test
    void combinesBundlesWithoutMutatingEitherInput() {
        ResourceBundle first = ResourceBundle.of(Map.of(OAK_LOG, 3L));
        ResourceBundle second = ResourceBundle.of(Map.of(OAK_LOG, 2L, STICK, 4L));

        ResourceBundle combined = first.plus(second);

        assertEquals(3L, first.amountOf(OAK_LOG));
        assertEquals(2L, second.amountOf(OAK_LOG));
        assertEquals(5L, combined.amountOf(OAK_LOG));
        assertEquals(4L, combined.amountOf(STICK));
    }

    @Test
    void rejectsNonPositiveQuantities() {
        assertThrows(IllegalArgumentException.class,
                () -> ResourceBundle.of(Map.of(OAK_LOG, 0L)));
        assertThrows(IllegalArgumentException.class,
                () -> ResourceBundle.of(Map.of(OAK_LOG, -1L)));
    }

    @Test
    void exposesAnImmutableQuantityMap() {
        ResourceBundle bundle = ResourceBundle.of(Map.of(OAK_LOG, 2L));
        assertThrows(UnsupportedOperationException.class,
                () -> bundle.amounts().put(STICK, 1L));
    }

    @Test
    void snapshotChecksAllRequiredQuantities() {
        ResourceSnapshot snapshot = new ResourceSnapshot(
                7L, ResourceBundle.of(Map.of(OAK_LOG, 4L, STICK, 1L)));

        assertTrue(snapshot.contains(ResourceBundle.of(Map.of(OAK_LOG, 3L, STICK, 1L))));
        assertFalse(snapshot.contains(ResourceBundle.of(Map.of(OAK_LOG, 5L))));
    }
}
