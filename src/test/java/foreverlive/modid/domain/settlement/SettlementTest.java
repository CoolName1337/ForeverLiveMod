package foreverlive.modid.domain.settlement;

import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SettlementTest {
    @Test
    void membershipChangesReturnNewAggregateWithoutMutatingOriginal() {
        Settlement settlement = Settlement.create("Oakford",
                new WorldPosition("minecraft:overworld", 10, 64, -20), 32);
        ActorId resident = ActorId.random();

        Settlement populated = settlement.withResident(resident);

        assertTrue(settlement.residents().isEmpty());
        assertEquals(Set.of(resident), populated.residents());
        assertTrue(populated.withResident(resident) == populated);
        assertTrue(populated.withoutResident(resident).residents().isEmpty());
    }

    @Test
    void validatesNameAndRadius() {
        WorldPosition center = new WorldPosition("minecraft:overworld", 0, 64, 0);
        assertThrows(IllegalArgumentException.class,
                () -> Settlement.create(" ", center, 32));
        assertThrows(IllegalArgumentException.class,
                () -> Settlement.create("Oakford", center, Settlement.MAX_RADIUS_BLOCKS + 1));
    }
}
