package foreverlive.modid.domain.economy.resource;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable quantity bundle for economic goods.
 *
 * <p>Amounts are integral units. Duplicate resource entries are combined by
 * {@link #plus(ResourceBundle)}; zero and negative quantities are never stored.</p>
 */
public final class ResourceBundle {
    private static final ResourceBundle EMPTY = new ResourceBundle(Map.of());

    private final Map<ResourceId, Long> amounts;

    private ResourceBundle(Map<ResourceId, Long> amounts) {
        this.amounts = Collections.unmodifiableMap(new LinkedHashMap<>(amounts));
    }

    public static ResourceBundle empty() {
        return EMPTY;
    }

    public static ResourceBundle of(Map<ResourceId, Long> amounts) {
        Objects.requireNonNull(amounts, "amounts");
        if (amounts.isEmpty()) return EMPTY;

        Map<ResourceId, Long> copy = new LinkedHashMap<>();
        amounts.forEach((id, amount) -> {
            Objects.requireNonNull(id, "resource id");
            Objects.requireNonNull(amount, "amount");
            if (amount <= 0L) {
                throw new IllegalArgumentException("Resource amounts must be positive");
            }
            copy.merge(id, amount, Math::addExact);
        });
        return new ResourceBundle(copy);
    }

    public boolean isEmpty() {
        return amounts.isEmpty();
    }

    public long amountOf(ResourceId id) {
        return amounts.getOrDefault(Objects.requireNonNull(id, "id"), 0L);
    }

    /** Returns an immutable view with deterministic insertion order. */
    public Map<ResourceId, Long> amounts() {
        return amounts;
    }

    public ResourceBundle plus(ResourceBundle other) {
        Objects.requireNonNull(other, "other");
        if (other.isEmpty()) return this;
        if (isEmpty()) return other;

        Map<ResourceId, Long> combined = new LinkedHashMap<>(amounts);
        other.amounts.forEach((id, amount) -> combined.merge(id, amount, Math::addExact));
        return new ResourceBundle(combined);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof ResourceBundle bundle
                && amounts.equals(bundle.amounts);
    }

    @Override
    public int hashCode() {
        return amounts.hashCode();
    }

    @Override
    public String toString() {
        return amounts.toString();
    }
}
