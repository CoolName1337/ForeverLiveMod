package foreverlive.modid.domain.settlement;

import java.util.List;
import java.util.Optional;

/** Persistence boundary for settlement aggregates. Implementations own lifecycle and storage. */
public interface SettlementRepository {
    boolean add(Settlement settlement);
    boolean update(Settlement settlement);
    Optional<Settlement> findByName(String name);
    List<Settlement> findAll();
}
