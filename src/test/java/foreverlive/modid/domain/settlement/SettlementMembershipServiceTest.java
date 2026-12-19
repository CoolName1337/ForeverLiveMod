package foreverlive.modid.domain.settlement;

import foreverlive.modid.domain.perception.WorldPosition;
import foreverlive.modid.domain.shared.ActorId;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

class SettlementMembershipServiceTest {
    @Test
    void joiningIsIdempotentAndAnAgentCannotJoinTwoPrimarySettlements() {
        InMemoryRepository repository = new InMemoryRepository();
        Settlement first = Settlement.create("Oakford", new WorldPosition("minecraft:overworld", 0, 64, 0), 32);
        Settlement second = Settlement.create("Pinewatch", new WorldPosition("minecraft:overworld", 200, 64, 0), 32);
        repository.add(first);
        repository.add(second);
        SettlementMembershipService membership = new SettlementMembershipService(repository);
        ActorId resident = ActorId.random();

        assertTrue(membership.join(first.id(), resident));
        assertTrue(membership.join(first.id(), resident));
        assertFalse(membership.join(second.id(), resident));
        assertEquals(first.id(), repository.findByResident(resident).orElseThrow().id());
        assertTrue(repository.findById(second.id()).orElseThrow().residents().isEmpty());
    }

    @Test
    void repositoryRejectsDuplicatePrimaryMembershipAcrossSettlements() {
        InMemoryRepository repository = new InMemoryRepository();
        Settlement first = Settlement.create("Oakford", new WorldPosition("minecraft:overworld", 0, 64, 0), 32);
        Settlement second = Settlement.create("Pinewatch", new WorldPosition("minecraft:overworld", 200, 64, 0), 32);
        ActorId resident = ActorId.random();
        repository.add(first.withResident(resident));

        assertFalse(repository.add(second.withResident(resident)));
        assertFalse(repository.update(second.withResident(resident)));
        assertEquals(first.id(), repository.findByResident(resident).orElseThrow().id());
    }

    @Test
    void leavingRequiresTheCurrentSettlement() {
        InMemoryRepository repository = new InMemoryRepository();
        Settlement settlement = Settlement.create("Oakford", new WorldPosition("minecraft:overworld", 0, 64, 0), 32);
        repository.add(settlement);
        SettlementMembershipService membership = new SettlementMembershipService(repository);
        ActorId resident = ActorId.random();

        assertTrue(membership.join(settlement.id(), resident));
        assertFalse(membership.leave(SettlementId.random(), resident));
        assertTrue(membership.leave(settlement.id(), resident));
        assertFalse(membership.leave(settlement.id(), resident));
        assertTrue(repository.findByResident(resident).isEmpty());
    }

    private static final class InMemoryRepository implements SettlementRepository {
        private final List<Settlement> values = new ArrayList<>();
        @Override public boolean add(Settlement settlement) {
            if (findById(settlement.id()).isPresent() || findByName(settlement.name()).isPresent()) return false;
            if (settlement.residents().stream().anyMatch(id -> findByResident(id).isPresent())) return false;
            values.add(settlement);
            return true;
        }
        @Override public boolean update(Settlement settlement) {
            if (settlement.residents().stream().anyMatch(id -> findByResident(id)
                    .filter(owner -> !owner.id().equals(settlement.id())).isPresent())) return false;
            for (int i = 0; i < values.size(); i++) {
                if (values.get(i).id().equals(settlement.id())) {
                    values.set(i, settlement);
                    return true;
                }
            }
            return false;
        }
        @Override public Optional<Settlement> findById(SettlementId id) {
            return values.stream().filter(value -> value.id().equals(id)).findFirst();
        }
        @Override public Optional<Settlement> findByName(String name) {
            return values.stream().filter(value -> value.name().equalsIgnoreCase(name)).findFirst();
        }
        @Override public Optional<Settlement> findByResident(ActorId resident) {
            return values.stream().filter(value -> value.residents().contains(resident)).findFirst();
        }
        @Override public List<Settlement> findAll() { return List.copyOf(values); }
    }
}
