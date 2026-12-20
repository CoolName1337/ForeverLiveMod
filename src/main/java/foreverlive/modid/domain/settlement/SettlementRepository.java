package foreverlive.modid.domain.settlement;

import foreverlive.modid.domain.shared.ActorId;
import java.util.List;
import java.util.Optional;

/** Persistence boundary for settlement aggregates. Implementations own lifecycle and storage. */
public interface SettlementRepository {
    boolean add(Settlement settlement);
    boolean update(Settlement settlement);
    Optional<Settlement> findById(SettlementId id);
    Optional<Settlement> findByName(String name);
    Optional<Settlement> findByResident(ActorId resident);
    List<Settlement> findAll();
}
