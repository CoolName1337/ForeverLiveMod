package foreverlive.modid.domain.economy.resource;

/**
 * Domain port for a source of economic goods.
 *
 * <p>Implementations may be backed by a Minecraft inventory, a household
 * warehouse, or an offline settlement ledger. Mutations must be atomic:
 * either every quantity in the bundle is transferred, or nothing is.</p>
 *
 * <p>Snapshots are for planning only. Callers must still use the atomic
 * mutation methods because the store may have changed since the snapshot.</p>
 */
public interface ResourceStore {
    ResourceSnapshot snapshot();

    boolean tryConsume(ResourceBundle cost);

    boolean tryStore(ResourceBundle goods);
}
