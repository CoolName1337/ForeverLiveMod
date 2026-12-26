package foreverlive.modid.domain.economy.resource;

import java.util.Objects;

/**
 * Immutable point-in-time view of a resource store.
 *
 * @param revision monotonically increasing store revision, used to detect stale plans
 * @param contents quantities available at the time of capture
 */
public record ResourceSnapshot(long revision, ResourceBundle contents) {
    public ResourceSnapshot {
        if (revision < 0L) {
            throw new IllegalArgumentException("revision must not be negative");
        }
        Objects.requireNonNull(contents, "contents");
    }

    public long amountOf(ResourceId id) {
        return contents.amountOf(id);
    }

    public boolean contains(ResourceBundle required) {
        Objects.requireNonNull(required, "required");
        for (var entry : required.amounts().entrySet()) {
            if (amountOf(entry.getKey()) < entry.getValue()) return false;
        }
        return true;
    }
}
